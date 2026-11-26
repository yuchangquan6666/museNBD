package com.whl.quickjs.wrapper;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 5.8.17: D 纯 Java 垫片——镜像 whl 旧包名 API（方法级注解，运行时保留，无成员）。
 * 与 fongmi 侧 com.fongmi.quickjs.JSMethod 同形（Annotation 子接口），仅包名不同。
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface JSMethod {
}
