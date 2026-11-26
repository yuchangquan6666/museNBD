package com.whl.quickjs.wrapper;

/**
 * 5.8.17: D 纯 Java 垫片——镜像 whl 旧包名 API，方法体内转发给 com.fongmi.quickjs.*。
 * whl 的 JSObject 是接口（QuickJSObject／QuickJSArray 为其实现类），本垫片同形。
 * 与 whl 原接口的唯一偏差：省去 getJSFunction／getJSFunctionProperty 两个方法——
 * 它们返回 com.whl.quickjs.wrapper.JSFunction，需另加第 8 个垫片类，而一阶段报告 §3.1
 * 的 whl API 并集（上游 whl 代两版 jar 实测）与新包名 jar 均未调用这两个方法，故不展开；
 * 若用户那份 jar（318,951B，公开渠道无副本）真机仍报这两个方法缺失，再补 JSFunction 一类。
 * 其余 *Property 系方法 fongmi 侧无同名方法，垫片内转调无 Property 后缀的同义方法。
 */
public interface JSObject {
    void decrementRefCount();

    Boolean getBoolean(String name);

    Boolean getBooleanProperty(String name);

    QuickJSContext getContext();

    Double getDouble(String name);

    Double getDoubleProperty(String name);

    Integer getIntProperty(String name);

    Integer getInteger(String name);

    JSArray getJSArray(String name);

    JSArray getJSArrayProperty(String name);

    JSObject getJSObject(String name);

    JSObject getJSObjectProperty(String name);

    Long getLong(String name);

    JSArray getNames();

    JSArray getOwnPropertyNames();

    long getPointer();

    Object getProperty(String name);

    int getRefCount();

    Throwable getStackTrace();

    String getString(String name);

    String getStringProperty(String name);

    void hold();

    boolean isAlive();

    boolean isRefCountZero();

    void release();

    void setProperty(String name, double value);

    void setProperty(String name, int value);

    void setProperty(String name, long value);

    void setProperty(String name, JSCallFunction value);

    void setProperty(String name, JSObject value);

    void setProperty(String name, Class<?> value);

    void setProperty(String name, String value);

    void setProperty(String name, boolean value);

    void setStackTrace(Throwable stackTrace);

    String stringify();
}
