package com.whl.quickjs.wrapper;

import android.util.Log;

import java.io.Closeable;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 5.8.17: D 纯 Java 垫片——镜像 whl 旧包名 API，方法体内转发给 com.fongmi.quickjs.*。
 * 蜘蛛 merge jar 只接上下文（不自建引擎）：并集引用的只有 getGlobalObject() 与
 * createNewJSArray()（fongmi 侧为 varargs 形，垫片内调 createNewJSArray(new Object[0])），
 * 其余方法为同库全表面向的兜底转发——用户那份 jar（318,951B，公开渠道无副本）的精确
 * API 集未核实，全表面向可一次覆盖，不因漏一个方法就现 NoSuchMethodError。
 * 未镜像的方法（需 whl 专属类型，并集未调用）：create(JSObjectCreator)／getCreator()／
 * getModuleLoader()／setModuleLoader()／setConsole()／setLeakDetectionListener()／
 * setEnableStackTrace()／call(JSObject, long, Object...)——见 BUILD_5817 已知边界。
 *
 * 设计优化落点：上下文包装以 WeakHashMap 按 fongmi 实例缓存（同一 fongmi 上下文只包一次，
 * 身份稳定、不重复分配、上下文释放后缓存项随弱键回收）；全局对象包装在上下文内懒存一份
 * （与 whl 原版 globalObject 字段同义，热点路径零重复分配）。
 */
public class QuickJSContext implements Closeable {

    private static final String TAG = "MuseWhlShim";

    private static final Map<com.fongmi.quickjs.QuickJSContext, QuickJSContext> sWrappers =
            Collections.synchronizedMap(
                    new WeakHashMap<com.fongmi.quickjs.QuickJSContext, QuickJSContext>());

    // F-3（2026-11-27）：native 加载成功自证只记一次；失败时 init() 粘滞重抛同一失败，
    // ensureNativeLoaded() 的 catch 行每次都记（见下）。
    private static final AtomicBoolean sNativeLoaded = new AtomicBoolean(false);

    static {
        Log.i(TAG, "muse5817 whl shim loaded: com.whl.quickjs.wrapper.QuickJSContext -> com.fongmi.quickjs.QuickJSContext");
    }

    private final com.fongmi.quickjs.QuickJSContext delegate;
    private JSObject globalObject;

    QuickJSContext(com.fongmi.quickjs.QuickJSContext delegate) {
        this.delegate = delegate;
    }

    static QuickJSContext wrap(com.fongmi.quickjs.QuickJSContext delegate) {
        if (delegate == null) return null;
        QuickJSContext wrapper = sWrappers.get(delegate);
        if (wrapper == null) {
            wrapper = new QuickJSContext(delegate);
            sWrappers.put(delegate, wrapper);
        }
        return wrapper;
    }

    /**
     * F-3 修法 A（2026-11-27）：wv 路从不走 fongmi 三路，QuickJSLoader.init() 是 .so 唯一
     * 加载入口。create() 前先暖 .so：与 fongmi 三路同一入口、同一语义；init() 幂等
     * （state.complete 后直接返回），失败粘滞（state.loadFailure，第二次调直接重抛同一失败）。
     * 成功每进程只记一次（AtomicBoolean 门控）；失败每次都记，记完原样重抛、不吞、不得返回 null。
     */
    private static void ensureNativeLoaded() {
        if (sNativeLoaded.get()) return;
        try {
            com.fongmi.quickjs.QuickJSLoader.init();
        } catch (Throwable t) {
            Log.e(TAG, "muse5817 whl native load failed: " + t.getClass().getName() + ": " + t.getMessage());
            throw t;
        }
        if (sNativeLoaded.compareAndSet(false, true)) {
            Log.i(TAG, "muse5817 whl native loaded: libquickjs-wrapper.so ok");
        }
    }

    public static QuickJSContext create() {
        ensureNativeLoaded();   // 新增：先暖 .so，再调 fongmi create()
        return wrap(com.fongmi.quickjs.QuickJSContext.create());
    }

    com.fongmi.quickjs.QuickJSContext getDelegate() {
        return delegate;
    }

    // ---- 并集引用的两个方法 ----

    public JSObject getGlobalObject() {
        if (globalObject == null) globalObject = QuickJSObject.wrap(this, delegate.getGlobalObject());
        return globalObject;
    }

    public JSArray createNewJSArray() {
        return QuickJSObject.wrapArray(this, delegate.createNewJSArray(new Object[0]));
    }

    // ---- 全表面向的兜底转发（与 whl 公开方法表逐项对过，见 BUILD_5817） ----

    public JSObject createNewJSObject() {
        return QuickJSObject.wrap(this, delegate.createNewJSObject());
    }

    public JSArray createNewJSArray(Object... values) {
        return QuickJSObject.wrapArray(this, delegate.createNewJSArray(values));
    }

    public Object evaluate(String code) {
        return QuickJSObject.wrapValue(this, delegate.evaluate(code));
    }

    public Object evaluate(String code, String fileName) {
        return QuickJSObject.wrapValue(this, delegate.evaluate(code, fileName));
    }

    public Object evaluateModule(String code) {
        return QuickJSObject.wrapValue(this, delegate.evaluateModule(code));
    }

    public Object evaluateModule(String code, String fileName) {
        return QuickJSObject.wrapValue(this, delegate.evaluateModule(code, fileName));
    }

    public Object getProperty(JSObject object, String name) {
        return QuickJSObject.wrapValue(this, delegate.getProperty(QuickJSObject.unwrap(object), name));
    }

    public void setProperty(JSObject object, String name, Object value) {
        delegate.setProperty(QuickJSObject.unwrap(object), name, QuickJSObject.unwrapValue(this, value));
    }

    public Object get(JSArray array, int index) {
        return QuickJSObject.wrapValue(this, delegate.get(QuickJSObject.unwrapArray(array), index));
    }

    public void set(JSArray array, Object value, int index) {
        delegate.set(QuickJSObject.unwrapArray(array), QuickJSObject.unwrapValue(this, value), index);
    }

    public int length(JSArray array) {
        return delegate.length(QuickJSObject.unwrapArray(array));
    }

    public Object getOwnPropertyNames(JSObject object) {
        Object names = delegate.getOwnPropertyNames(QuickJSObject.unwrap(object));
        if (names instanceof com.fongmi.quickjs.JSArray) {
            return QuickJSObject.wrapArray(this, (com.fongmi.quickjs.JSArray) names);
        }
        return QuickJSObject.wrapValue(this, names);
    }

    public Object parse(String code) {
        return QuickJSObject.wrapValue(this, delegate.parse(code));
    }

    public JSObject parseJSON(String code) {
        Object value = delegate.parse(code);
        if (value instanceof com.fongmi.quickjs.JSObject) {
            return QuickJSObject.wrap(this, (com.fongmi.quickjs.JSObject) value);
        }
        return createNewJSObject();
    }

    public String stringify(JSObject object) {
        return delegate.stringify(QuickJSObject.unwrap(object));
    }

    public byte[] compile(String code) {
        return delegate.compile(code);
    }

    public byte[] compile(String code, String fileName) {
        return delegate.compile(code, fileName);
    }

    public byte[] compileModule(String code) {
        return delegate.compileModule(code);
    }

    public byte[] compileModule(String code, String fileName) {
        return delegate.compileModule(code, fileName);
    }

    public Object execute(byte[] bytecode) {
        return QuickJSObject.wrapValue(this, delegate.execute(bytecode));
    }

    public void freeValue(JSObject object) {
        delegate.freeValue(QuickJSObject.unwrap(object));
    }

    public void hold(JSObject object) {
        delegate.hold(QuickJSObject.unwrap(object));
    }

    public boolean isLiveObject(JSObject object) {
        return delegate.isLiveObject(QuickJSObject.unwrap(object));
    }

    public void destroy() {
        delegate.destroy();
    }

    @Override
    public void close() {
        delegate.close();
    }

    public void runGC() {
        delegate.runGC();
    }

    public void setMaxStackSize(int size) {
        delegate.setMaxStackSize(size);
    }

    public void setMemoryLimit(int size) {
        delegate.setMemoryLimit(size);
    }

    public void throwJSException(String message) {
        delegate.throwJSException(message);
    }

    public void dumpMemoryUsage() {
        delegate.dumpMemoryUsage();
    }

    public void dumpMemoryUsage(File file) {
        delegate.dumpMemoryUsage(file);
    }

    public void dumpObjects() {
        delegate.dumpObjects();
    }

    public void dumpObjects(File file) {
        delegate.dumpObjects(file);
    }

    public long getCurrentThreadId() {
        return delegate.getCurrentThreadId();
    }

    /** fongmi 侧 getCallFunctionMapSize() 为包内方法，无法转发；返回垫片累计适配的回调数（诊断近似）。 */
    public int getCallFunctionMapSize() {
        return QuickJSObject.adaptedCallbackCount();
    }

    public void removeCallFunction(int id) {
        delegate.removeCallFunction(id);
    }

    public Object callFunctionBack(int id, Object... args) {
        return QuickJSObject.wrapValue(this, delegate.callFunctionBack(id, QuickJSObject.unwrapValues(this, args)));
    }

    public List<JSObject> getObjectRecords() {
        List<com.fongmi.quickjs.JSObject> records = delegate.getObjectRecords();
        List<JSObject> out = new ArrayList<>(records.size());
        for (com.fongmi.quickjs.JSObject record : records) out.add(QuickJSObject.wrap(this, record));
        return out;
    }

    public void releaseObjectRecords() {
        delegate.releaseObjectRecords();
    }

    public void releaseObjectRecords(boolean force) {
        delegate.releaseObjectRecords(force);
    }
}
