package anti.dingtalk.recall;

import android.graphics.Color;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;

import java.lang.reflect.Executable;
import java.lang.reflect.Method;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * <h2>模块入口</h2>
 *
 * <p>宿主类、字段和方法由 {@link Metadata} 在安装时一次性解析。</p>
 *
 * <p>由 {@code META-INF/xposed/java_init.list} 指定。</p>
 * <p>libxposed 在钉钉进程里实例化本类，并对每个加载的包回调一次 {@link #onPackageReady}。</p>
 * <p>把 {@code recallStatus()} / {@code shieldStatus()} 固定返回 0，并抓取 Adapter 绘制的
 * View，按对应的 Item 判断是否是撤回消息。</p>
 * <p>不动消息数据、不发网络请求、对方完全无感。</p>
 */
public class MainModule extends XposedModule {

    private volatile Metadata metadata;

    /**
     * 每个进程都会被回调一次。钉钉是多进程应用，所以这里会被调用多次，但只有包名匹配的进程需要装 hook。
     * <p>选 {@code onPackageReady} 而不是更早的 {@code onPackageLoaded}，是因为此时
     * {@code getClassLoader()} 已经能加载到钉钉自己的类。</p>
     */
    @Override
    public void onPackageReady(PackageReadyParam param) {
        if (!Constants.DINGTALK_PACKAGE.equals(param.getPackageName())) {
            return;
        }

        try {
            metadata = new Metadata(param.getClassLoader());
            doubleLog(Log.INFO, "reflect succeeded");
        } catch (Throwable tr) {
            doubleLog(Log.ERROR, "reflect failed:", tr);
            return;
        }
        hookMessageFlags();
        hookChatList();
    }

    /**
     * 反撤回的三个 hook。
     * {@code recallStatus()} 是「自己撤回」。
     * {@code shieldStatus()} 是「被群主/管理员撤回」。
     * 固定返回 0 之后，钉钉就认为这条消息从没被撤回，一切照旧渲染。
     * {@code canRecall()} 决定「长按菜单里能不能撤回」。
     * 原逻辑只允许撤回自己 24 小时内的消息；这里恒为 true。
     */

    private void hookMessageFlags() {
        installHook(metadata.getRecallMethod(), _ -> 0);
        installHook(metadata.getShieldMethod(), _ -> 0);
        installHook(metadata.getCanRecallMethod(), _ -> true);
    }

    /**
     * 挂聊天列表的条目生成方法，在每条消息渲染时决定要不要加「已撤回」。
     *
     * <p>{@code getView(int position, View convertView, ViewGroup parent)} 每显示一条数据就调一次；
     * 在 {@code chain.proceed()} 之后，用同一次调用的 {@code position} 调
     * {@code getItem(position)} 取出未加工的数据，再解出 Message。</p>
     */
    private void hookChatList() {
        // getItem 每绑定一次就查一次；这里是 public 方法，直接用 Method.invoke 即可。
        final Method viewMethod = metadata.getViewMethod();
        final Method itemMethod = metadata.getItemMethod();
        installHook(viewMethod, chain -> {
            // 先让钉钉把这一条正常画出来
            Object result = chain.proceed();
            // chain.getThisObject()获取Adapter实例
            // chain.getArg(0)就是position反查这条数据（适配器里的实体）
            Object item = itemMethod.invoke(chain.getThisObject(), chain.getArg(0));
            Object message = metadata.asMessage(item);

            if (message != null && result instanceof ViewGroup itemView) {
                // 真实撤回状态从字段读，再决定加不加灰字
                updateTip(itemView, metadata.tipTextOf(message));
            }
            return result;
        });
    }

    /**
     * 统一的 hook 封装：失败只记日志、不抛出去。
     *
     * <p>libxposed 的用法是 {@code hook(可执行体).intercept(Hooker)}；
     * 返回的 HookHandle 还能设置优先级等，这里用不到就丢弃。</p>
     */
    private void installHook(Executable executable, Hooker hooker) {
        try {
            hook(executable).intercept(hooker);
        } catch (Throwable tr) {
            doubleLog(Log.ERROR, "hook " + executable + " failed", tr);
        }
    }

    /**
     * 根据这一条是否是撤回消息，往条目视图里加/去灰字。
     *
     * <p>灰字挂在条目根视图的直接子 View 上，并带 {@link Constants#TIP_TAG} 标记。复用到普通消息时，
     * 扫描直接子 View 把它摘掉；复用到另一条撤回消息时直接改文案。</p>
     *
     * @param itemView 钉钉返回的条目根视图（复用中，可能上次显示的是别的消息）
     * @param text     灰字文案 (null表示没撤回)
     */
    private void updateTip(ViewGroup itemView, String text) {
        TextView tip = findTip(itemView);
        if (tip != null) {
            if (text != null) {
                // 已经加过：更新文案即可，避免重复 addView
                tip.setText(text);
            } else {
                // 这个 View 被复用到了普通消息上：把上次加的灰字摘掉
                itemView.removeView(tip);
            }
        } else if (text != null) {
            ViewGroup.LayoutParams params = createParams(itemView);
            if (params == null) {
                doubleLog(Log.WARN, "unsupported Layout: " + itemView.getClass().getName());
                return;
            }
            attachTip(itemView, params, text);
        }
    }

    /**
     * 在条目的直接子 View 里找我们加的灰字。
     * <p>带标记的 View 一定是我们自己创建的 {@link TextView}，不会误伤宿主的子 View。</p>
     */
    private TextView findTip(ViewGroup itemView) {
        int count = itemView.getChildCount();
        // 条目根布局通常只有几个直接子 View；超过 10 个仍继续扫描，但会记日志便于排查。
        if (count > 10) {
            doubleLog(Log.WARN, "long ViewGroup" + itemView.getClass().getName());
        }
        for (int i = 0; i < count; i++) {
            View child = itemView.getChildAt(i);
            if (child instanceof TextView textView && child.getTag() == Constants.TIP_TAG) {
                return textView;
            }
        }
        return null;
    }

    /**
     * 按条目根布局创建灰字的 LayoutParams。
     *
     * <p>不同父容器要配不同的 LayoutParams，否则运行时会 {@code ClassCastException}。
     * 这里按类型分三支：</p>
     * <ul>
     *   <li>LinearLayout：追加为最后一个子 View，自然排在内容下面；</li>
     *   <li>RelativeLayout / FrameLayout：占满宽度并贴底。</li>
     * </ul>
     *
     * @return 可用的 LayoutParams；不支持的根布局返回 {@code null}
     */
    private ViewGroup.LayoutParams createParams(ViewGroup itemView) {
        int width = ViewGroup.LayoutParams.MATCH_PARENT;
        int height = ViewGroup.LayoutParams.WRAP_CONTENT;

        if (itemView instanceof LinearLayout) {
            return new LinearLayout.LayoutParams(width, height);
        } else if (itemView instanceof RelativeLayout) {
            RelativeLayout.LayoutParams params = new RelativeLayout.LayoutParams(width, height);
            params.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
            return params;
        } else if (itemView instanceof FrameLayout) {
            FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(width, height);
            params.gravity = Gravity.BOTTOM;
            return params;
        } else {
            return null;
        }
    }

    /**
     * 创建灰字控件并加入条目视图；字号和颜色见 {@link Constants}。
     * <p>字号用 {@link TypedValue#COMPLEX_UNIT_SP}（随系统字体缩放），LayoutParams 由
     * {@link #createParams(ViewGroup)} 提供。</p>
     */
    private void attachTip(ViewGroup itemView, ViewGroup.LayoutParams params, String text) {
        TextView tip = new TextView(itemView.getContext());
        tip.setText(text);
        tip.setTextSize(TypedValue.COMPLEX_UNIT_SP, Constants.TIP_TEXT_SIZE_SP);
        // 固定灰色：钉钉自己在深色主题下的系统提示也是灰色，实测可读，所以不跟随主题。
        tip.setTextColor(Color.parseColor(Constants.COLOR));
        tip.setGravity(Gravity.CENTER_HORIZONTAL);
        tip.setTag(Constants.TIP_TAG);
        itemView.addView(tip, params);
    }


    /**
     * 不带异常对象的双写日志。
     */
    private void doubleLog(int priority, String message) {
        doubleLog(priority, message, null);
    }

    /**
     * 双写日志：
     * <ul>
     *   <li>{@link Log#println} 写到 logcat —— 用 {@code adb logcat -s AntiDingtalkRecall} 直接看；</li>
     *   <li>{@link XposedInterface#log} 写到 LSPosed 自己的日志页 —— 不接电脑时也能在手机上翻。</li>
     * </ul>
     */
    private void doubleLog(int priority, String message, Throwable tr) {
        Log.println(priority, Constants.TAG, message + Log.getStackTraceString(tr));
        log(priority, Constants.TAG, message, tr);
    }
}