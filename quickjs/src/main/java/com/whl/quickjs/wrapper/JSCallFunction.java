package com.whl.quickjs.wrapper;

/**
 * 5.8.17: D 纯 Java 垫片——镜像 whl 旧包名 API，方法体内转发给 com.fongmi.quickjs.*。
 * 蜘蛛 merge jar 按旧包名 com.whl.quickjs.wrapper.* 编译，NBD 宿主与 quickjs 插件里只有
 * 新包名 com.fongmi.quickjs.*，路由表又不认 com.whl.*，故解析失败（REPORT_5816）。
 * 本类与同包其余 6 个公开垫片类只做类型／方法转发，不碰 native 层（.so 只有 fongmi 一套符号）。
 */
public interface JSCallFunction {
    Object call(Object... args);
}
