package com.whl.quickjs.wrapper;

import java.util.Map;

/**
 * 5.8.17: D 纯 Java 垫片——镜像 whl 旧包名 API。
 * 注意与 fongmi 侧的区别：whl 的 MapCreator 是 create()／createMap()／toMap() 三方法，
 * fongmi 的 com.fongmi.quickjs.MapCreator 只有一个 get()——两者不可直接互换，
 * 转发处（QuickJSObject 的 toMap 系适配）以 create() 为 get() 的对等体，见 BUILD_5817。
 */
public interface MapCreator {
    Map<String, Object> create();

    Map<String, Object> createMap();

    Map<String, Object> toMap();
}
