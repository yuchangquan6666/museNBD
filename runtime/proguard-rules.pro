-dontobfuscate
-keep class com.fongmi.chaquo.** { public *; }
-keep class com.fongmi.quickjs.** { public *; }
-keep class com.fongmi.nodejs.** { public *; }
-keep class com.xunlei.downloadlib.** { public *; }
# 5.8.17: D 垫片类只被蜘蛛 jar 反射／路由加载，插件代码内无引用，R8 收缩会误删，须 keep。
-keep class com.whl.quickjs.wrapper.** { *; }
