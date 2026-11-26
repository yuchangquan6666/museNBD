package com.whl.quickjs.wrapper;

/**
 * 5.8.17: D 纯 Java 垫片——镜像 whl 旧包名 API（接口，继承 JSObject，与 fongmi 侧同形）。
 */
public interface JSArray extends JSObject {
    int length();

    Object get(int index);

    void set(Object value, int index);
}
