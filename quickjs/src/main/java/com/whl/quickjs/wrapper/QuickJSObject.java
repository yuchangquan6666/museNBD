package com.whl.quickjs.wrapper;

import android.util.Log;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 5.8.17: D 纯 Java 垫片——镜像 whl 旧包名 API，方法体内转发给 com.fongmi.quickjs.*。
 * 本类是全部 whl↔fongmi 类型转换的唯一集中点（结构优化落点）：包／拆包只在这里做，
 * JSObject／JSArray／QuickJSContext 三类共享，不各自重复。
 *
 * 转换规则（双向对称，任一方向漏包的值都原样透传）：
 * - whl JSObject／JSArray → 其内持的 fongmi delegate；fongmi JSObject／JSArray → 新包的 whl 包装；
 * - whl JSCallFunction → 适配成 fongmi JSCallFunction（入参包成 whl、出参拆回 fongmi）；
 * - Object[]／List／Map 容器逐元素浅转换；String／Number／Boolean／Class 等其余值原样透传。
 *
 * 已知边界（见 BUILD_5817）：whl 的 getJSFunction／getJSFunctionProperty 未镜像（需第 8 类，
 * 并集未调用）；checkRefCountIsZero 不调 fongmi 的包内方法，改为本地判零抛错，同义。
 */
public class QuickJSObject implements JSObject {

    private static final String TAG = "MuseWhlShim";
    private static final AtomicBoolean sBridgeLogged = new AtomicBoolean();
    /** fongmi 侧的回调表大小不可见（getCallFunctionMapSize 为包内方法）；此处计垫片累计适配的回调数，仅作诊断近似。 */
    private static final java.util.concurrent.atomic.AtomicInteger sAdaptedCallbacks = new java.util.concurrent.atomic.AtomicInteger();

    static {
        Log.i(TAG, "muse5817 whl shim loaded: com.whl.quickjs.wrapper.QuickJSObject -> com.fongmi.quickjs.QuickJSObject");
    }

    final QuickJSContext context;
    final com.fongmi.quickjs.JSObject delegate;

    public QuickJSObject(QuickJSContext context, long pointer) {
        this.context = context;
        this.delegate = new com.fongmi.quickjs.QuickJSObject(context.getDelegate(), pointer);
    }

    QuickJSObject(QuickJSContext context, com.fongmi.quickjs.JSObject delegate) {
        this.context = context;
        this.delegate = delegate;
    }

    // ---- 集中转换（包内共享） ----

    static com.fongmi.quickjs.JSObject unwrap(JSObject value) {
        if (value == null) return null;
        if (value instanceof QuickJSObject) return ((QuickJSObject) value).delegate;
        throw new IllegalArgumentException("muse5817 whl shim: JSObject is not a Muse shim wrapper: " + value.getClass().getName());
    }

    static com.fongmi.quickjs.JSArray unwrapArray(JSArray value) {
        if (value == null) return null;
        com.fongmi.quickjs.JSObject raw = unwrap(value);
        if (raw instanceof com.fongmi.quickjs.JSArray) return (com.fongmi.quickjs.JSArray) raw;
        throw new IllegalArgumentException("muse5817 whl shim: JSArray delegate is not a fongmi JSArray");
    }

    static JSObject wrap(QuickJSContext context, com.fongmi.quickjs.JSObject value) {
        if (value == null) return null;
        if (value instanceof com.fongmi.quickjs.JSArray) return wrapArray(context, (com.fongmi.quickjs.JSArray) value);
        return new QuickJSObject(context, value);
    }

    static JSArray wrapArray(QuickJSContext context, com.fongmi.quickjs.JSArray value) {
        if (value == null) return null;
        return new QuickJSArray(context, value);
    }

    /** fongmi 值 → whl 值。context 为 null 时按值自身的 fongmi 上下文现包（桥接静态入口用）。 */
    static Object wrapValue(QuickJSContext context, Object value) {
        if (value instanceof com.fongmi.quickjs.JSObject) {
            com.fongmi.quickjs.JSObject raw = (com.fongmi.quickjs.JSObject) value;
            QuickJSContext ctx = context != null ? context : QuickJSContext.wrap(raw.getContext());
            return wrap(ctx, raw);
        }
        if (value instanceof Object[]) {
            Object[] array = (Object[]) value;
            Object[] out = new Object[array.length];
            for (int i = 0; i < array.length; i++) out[i] = wrapValue(context, array[i]);
            return out;
        }
        if (value instanceof List) {
            List<Object> out = new ArrayList<>(((List<?>) value).size());
            for (Object item : (List<?>) value) out.add(wrapValue(context, item));
            return out;
        }
        if (value instanceof Map) {
            Map<Object, Object> out = new HashMap<>();
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) out.put(entry.getKey(), wrapValue(context, entry.getValue()));
            return out;
        }
        return value;
    }

    /** whl 值 → fongmi 值。context 为 null 时按值自身的 fongmi 上下文现包（桥接静态入口用）。 */
    static Object unwrapValue(QuickJSContext context, Object value) {
        if (value instanceof JSObject) return unwrap((JSObject) value);
        if (value instanceof JSCallFunction) return adaptCallFunction(context, (JSCallFunction) value);
        if (value instanceof Object[]) {
            Object[] array = (Object[]) value;
            Object[] out = new Object[array.length];
            for (int i = 0; i < array.length; i++) out[i] = unwrapValue(context, array[i]);
            return out;
        }
        if (value instanceof List) {
            List<Object> out = new ArrayList<>(((List<?>) value).size());
            for (Object item : (List<?>) value) out.add(unwrapValue(context, item));
            return out;
        }
        if (value instanceof Map) {
            Map<Object, Object> out = new HashMap<>();
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) out.put(entry.getKey(), unwrapValue(context, entry.getValue()));
            return out;
        }
        return value;
    }

    static Object[] unwrapValues(QuickJSContext context, Object[] values) {
        if (values == null) return new Object[0];
        Object[] out = new Object[values.length];
        for (int i = 0; i < values.length; i++) out[i] = unwrapValue(context, values[i]);
        return out;
    }

    static com.fongmi.quickjs.JSCallFunction adaptCallFunction(QuickJSContext context, JSCallFunction fn) {
        if (fn == null) return null;
        sAdaptedCallbacks.incrementAndGet();
        return args -> {
            Object[] wrapped = new Object[args == null ? 0 : args.length];
            for (int i = 0; i < wrapped.length; i++) wrapped[i] = wrapValue(context, args[i]);
            return unwrapValue(context, fn.call(wrapped));
        };
    }

    static int adaptedCallbackCount() {
        return sAdaptedCallbacks.get();
    }

    static com.fongmi.quickjs.MapCreator adaptMapCreator(MapCreator creator) {
        if (creator == null) return null;
        return creator::create;
    }

    // ---- JS→Java 桥接：fongmi 侧无直接对等体，手写（并集第 5 个方法引用） ----
    // whl 原实现是 setProperty 回调的 lambda 体：JS 调 Java 方法时经此桥接。
    // 入参拆包（whl→fongmi）、出参打包（fongmi→whl），与 whl 原行为一致。
    // 异常路径与 whl 原版一字同：吞错返 null（5.8.18 D-1 修法③，REVIEW_5817 D-1／
    // REREAD_5817 第三处理）；与 whl 不同的是先落一行自证日志再返 null，
    // 只在出错路径出现，不污染常态。

    public static Object a(Method method, Object target, Object[] args) {
        if (sBridgeLogged.compareAndSet(false, true)) {
            Log.i(TAG, "muse5817 whl shim bridge hit: QuickJSObject.a " + method);
        }
        try {
            Object result = method.invoke(target, unwrapValues(null, args));
            return wrapValue(null, result);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            Log.i(TAG, "muse5817 whl shim swallow: " + method.getName() + " "
                    + (cause == null ? e.getClass().getName() : cause.getClass().getName()));
            return null;
        } catch (IllegalAccessException | IllegalArgumentException e) {
            Log.i(TAG, "muse5817 whl shim swallow: " + method.getName() + " " + e.getClass().getName());
            return null;
        }
    }

    // ---- JSObject 转发 ----

    @Override
    public void decrementRefCount() {
        delegate.decrementRefCount();
    }

    @Override
    public Boolean getBoolean(String name) {
        return delegate.getBoolean(name);
    }

    @Override
    public Boolean getBooleanProperty(String name) {
        return delegate.getBoolean(name);
    }

    @Override
    public QuickJSContext getContext() {
        return context;
    }

    @Override
    public Double getDouble(String name) {
        return delegate.getDouble(name);
    }

    @Override
    public Double getDoubleProperty(String name) {
        return delegate.getDouble(name);
    }

    @Override
    public Integer getIntProperty(String name) {
        return delegate.getInteger(name);
    }

    @Override
    public Integer getInteger(String name) {
        return delegate.getInteger(name);
    }

    @Override
    public JSArray getJSArray(String name) {
        return wrapArray(context, delegate.getJSArray(name));
    }

    @Override
    public JSArray getJSArrayProperty(String name) {
        return wrapArray(context, delegate.getJSArray(name));
    }

    @Override
    public JSObject getJSObject(String name) {
        return wrap(context, delegate.getJSObject(name));
    }

    @Override
    public JSObject getJSObjectProperty(String name) {
        return wrap(context, delegate.getJSObject(name));
    }

    @Override
    public Long getLong(String name) {
        return delegate.getLong(name);
    }

    @Override
    public JSArray getNames() {
        return wrapArray(context, delegate.getNames());
    }

    @Override
    public JSArray getOwnPropertyNames() {
        Object names = delegate.getContext().getOwnPropertyNames(delegate);
        if (names instanceof com.fongmi.quickjs.JSArray) return wrapArray(context, (com.fongmi.quickjs.JSArray) names);
        return context.createNewJSArray();
    }

    @Override
    public long getPointer() {
        return delegate.getPointer();
    }

    @Override
    public Object getProperty(String name) {
        return wrapValue(context, delegate.getProperty(name));
    }

    @Override
    public int getRefCount() {
        return delegate.getRefCount();
    }

    @Override
    public Throwable getStackTrace() {
        return delegate.getStackTrace();
    }

    @Override
    public String getString(String name) {
        return delegate.getString(name);
    }

    @Override
    public String getStringProperty(String name) {
        return delegate.getString(name);
    }

    @Override
    public void hold() {
        delegate.hold();
    }

    @Override
    public boolean isAlive() {
        return delegate.isAlive();
    }

    @Override
    public boolean isRefCountZero() {
        return delegate.isRefCountZero();
    }

    @Override
    public void release() {
        delegate.release();
    }

    @Override
    public void setProperty(String name, double value) {
        delegate.setProperty(name, value);
    }

    @Override
    public void setProperty(String name, int value) {
        delegate.setProperty(name, value);
    }

    @Override
    public void setProperty(String name, long value) {
        delegate.setProperty(name, value);
    }

    @Override
    public void setProperty(String name, JSCallFunction value) {
        delegate.setProperty(name, adaptCallFunction(context, value));
    }

    @Override
    public void setProperty(String name, JSObject value) {
        delegate.setProperty(name, unwrap(value));
    }

    @Override
    public void setProperty(String name, Class<?> value) {
        delegate.setProperty(name, value);
    }

    @Override
    public void setProperty(String name, String value) {
        delegate.setProperty(name, value);
    }

    @Override
    public void setProperty(String name, boolean value) {
        delegate.setProperty(name, value);
    }

    @Override
    public void setStackTrace(Throwable stackTrace) {
        delegate.setStackTrace(stackTrace);
    }

    @Override
    public String stringify() {
        return delegate.stringify();
    }

    /** fongmi 的同名方法是包内可见，垫片内不跨包调用，改为本地判零抛错，同义。 */
    public final void checkRefCountIsZero() {
        if (delegate.isRefCountZero()) {
            throw new IllegalStateException("muse5817 whl shim: JSObject refCount is zero");
        }
    }

    @Override
    public int hashCode() {
        return delegate.hashCode();
    }

    @Override
    public String toString() {
        return delegate.toString();
    }
}
