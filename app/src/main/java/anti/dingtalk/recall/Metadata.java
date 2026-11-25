package anti.dingtalk.recall;

import android.view.View;
import android.view.ViewGroup;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * 宿主元数据：在构造时一次性解析 MessageImpl / Message / ChatItemAdapter 的类、字段和方法。
 * 构造成功后所有元数据都是 final，之后只读。
 */
public class Metadata {


    /**
     * {@code com.alibaba.wukong.im.Message} 的 Class 对象，用于字段类型匹配和 isInstance。
     * <p>在构造器里从宿主 ClassLoader 加载，之后只读。</p>
     */
    private final Class<?> messageItf;

    /**
     * {@code MessageImpl.mRecallStatus} 字段句柄：自己撤回
     */
    private final Field recallField;

    /**
     * {@code MessageImpl.mShieldStatus} 字段句柄：群主/管理员撤回
     */
    private final Field shieldField;

    private final Method recallMethod;

    private final Method shieldMethod;

    private final Method canRecallMethod;

    private final Method viewMethod;

    private final Method itemMethod;

    /**
     * item 类 -> 它内部「类型是 {@code Message} 或其子类型」的候选字段。
     *
     * <p>key 用 {@link WeakHashMap} 弱引用，value 用 {@link WeakReference} 包一层：
     * {@code Field[]} 会反向引用声明它的 Class，如果 value 是强引用，就会形成
     * value → Field → Class(key) 的强链，弱 key 永远不会被回收。</p>
     */
    private final Map<Class<?>, WeakReference<Field[]>> itemMessageFields =
            Collections.synchronizedMap(new WeakHashMap<>());

    /**
     * 从宿主 ClassLoader 解析类、字段和方法；任何一项失败都会抛出
     *
     * @throws ClassNotFoundException 宿主类缺失或改名
     * @throws NoSuchFieldException   撤回字段改名
     * @throws NoSuchMethodException  撤回 getter / getView / getItem 改名
     */
    public Metadata(ClassLoader classLoader) throws
            ClassNotFoundException, NoSuchFieldException, NoSuchMethodException {
        Class<?> messageImpl = classLoader.loadClass(Constants.MESSAGE_IMPL);
        recallField = messageImpl.getField("mRecallStatus");
        shieldField = messageImpl.getField("mShieldStatus");
        recallMethod = messageImpl.getDeclaredMethod("recallStatus");
        shieldMethod = messageImpl.getDeclaredMethod("shieldStatus");
        canRecallMethod = messageImpl.getDeclaredMethod("canRecall");
        messageItf = classLoader.loadClass(Constants.MESSAGE_ITF);
        Class<?> adapterImpl = classLoader.loadClass(Constants.ADAPTER_IMPL);
        viewMethod = adapterImpl.getMethod("getView", int.class, View.class, ViewGroup.class);
        itemMethod = adapterImpl.getMethod("getItem", int.class);
    }

    public Method getRecallMethod() {
        return recallMethod;
    }

    public Method getShieldMethod() {
        return shieldMethod;
    }

    public Method getCanRecallMethod() {
        return canRecallMethod;
    }

    public Method getViewMethod() {
        return viewMethod;
    }

    public Method getItemMethod() {
        return itemMethod;
    }

    /**
     * 灰字文案：管理员屏蔽撤回和被本人撤回，用不同措辞更好辨认。
     */
    public String tipTextOf(Object message) {
        if (fieldInt(message, recallField) != 0) return Constants.RECALL_TEXT;
        if (fieldInt(message, shieldField) != 0) return Constants.SHIELD_TEXT;
        return null;
    }

    /**
     * 读一个 int 字段（已有 Field 句柄时用），读不到返回 0。
     */
    private int fieldInt(Object target, Field field) {
        if (target == null || field == null) {
            return 0;
        }
        try {
            return field.getInt(target);
        } catch (Throwable e) {
            return 0;
        }
    }

    /**
     * 从适配器返回的条目对象里取出 {@code Message}。
     *
     * <p>列表数据有两种可能：直接就是 {@code Message} 实现，
     * 或者是一个包着 Message 的模型对象（例如某个 ViewModel）。两种都兼容。</p>
     *
     * <p>包装模型按字段类型查找：{@code Message} 或其子类型；候选字段按 item 类缓存。</p>
     */
    public Object asMessage(Object item) {
        if (item == null) {
            return null;
        }
        // 本身就是 Message，最常见的情况；这一步不查缓存也不扫字段
        if (messageItf.isInstance(item)) {
            return item;
        }
        // 否则当作「包了一层」的模型：按 Class 查缓存的候选字段
        for (Field field : messageFieldsOf(item.getClass())) {
            try {
                Object value = field.get(item);
                if (value != null) {
                    return value;
                }
            } catch (Exception ignored) {}
        }
        return null;
    }

    /**
     * 取某个 item 类的候选字段，按需扫描并缓存。
     * <p>缓存值被 GC 清掉后会重新扫描；并发 miss 时可能重复扫描，结果相同。</p>
     */
    private Field[] messageFieldsOf(Class<?> itemClass) {
        return itemMessageFields.compute(itemClass, (clazz, ref) -> {
            if (ref != null && ref.get() != null) {
                return ref; // 引用仍有效，保留原引用
            }
            List<Field> fields = new ArrayList<>();
            for (Class<?> clazz1 = clazz; clazz1 != null && clazz1 != Object.class;
                 clazz1 = clazz1.getSuperclass()) {
                for (Field field : clazz1.getDeclaredFields()) {
                    if (!messageItf.isAssignableFrom(field.getType())) {
                        continue;
                    }
                    field.setAccessible(true);
                    fields.add(field);
                }
            }
            return new WeakReference<>(fields.toArray(new Field[0]));
        }).get();
    }
}
