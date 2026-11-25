package anti.dingtalk.recall;

import android.widget.TextView;

/**
 * 全局常量：日志 tag、宿主包名/类名、灰字文案与样式。
 *
 * <p>宿主类名集中在这里；{@code MessageImpl} 的字段名（{@code mRecallStatus} /
 * {@code mShieldStatus}）在 {@link Metadata} 里。</p>
 */
final class Constants {

    /**
     * 模块所有日志的 tag，用 {@code adb logcat -s AntiDingtalkRecall} 过滤。
     */
    static final String TAG = "AntiDingtalkRecall";
    /**
     * 目标应用：钉钉。
     */
    static final String DINGTALK_PACKAGE = "com.alibaba.android.rimet";
    /**
     * 钉钉消息实现类（Wukong IM SDK，类名/方法名没有混淆，可以直接按名字用）。
     */
    static final String MESSAGE_IMPL = "com.alibaba.wukong.im.message.MessageImpl";
    /**
     * 钉钉消息接口，用来按类型匹配 Message。
     */
    static final String MESSAGE_ITF = "com.alibaba.wukong.im.Message";
    /**
     * 聊天消息列表的适配器。这个类名最可能变化；加载或 hook 失败时日志会出现
     * {@code hook ... failed}。
     */
    static final String ADAPTER_IMPL = "com.alibaba.android.dingtalkim.adapters.ChatItemAdapter";
    /**
     * 灰字：本人撤回。
     */
    static final String RECALL_TEXT = "已撤回";
    /**
     * 灰字：群主/管理员撤回。
     */
    static final String SHIELD_TEXT = "群主/管理员撤回";

    /**
     * 灰字字号（sp）：随系统字体缩放。
     */
    static final int TIP_TEXT_SIZE_SP = 12;

    /**
     * 灰字颜色：固定浅灰，不跟随主题。
     */
    static final String COLOR = "#808080";

    /**
     * 打在灰字 {@link TextView} 上的私有标记，用于条目复用时认出「这是上次加的那行字」。
     *
     * <p>旧实现用 {@code WeakHashMap<View, TextView>} 记录条目和灰字的关系，但 value
     * 被 {@code addView} 后会通过 {@code mParent} 反向强引用 key，key 永远不是弱可达，
     * 于是 entry 永远不会被回收，已关闭会话的条目（以及它的 Activity）会被一直拖住。
     * 现在标记打在灰字<b>自己</b>身上：条目复用时扫描直接子 View 就能找到它，没有任何
     * 外部引用；条目被丢弃时，灰字随视图树一起回收。</p>
     */
    static final Object TIP_TAG = new Object();

    private Constants() {
    }
}
