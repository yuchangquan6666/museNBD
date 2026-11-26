package com.whl.quickjs.wrapper;

/**
 * 5.8.17: D 纯 Java 垫片的包内实现类（非公开 API 面）。
 * whl 原版同名类是公开的（QuickJSArray extends QuickJSObject implements JSArray），
 * 但一阶段报告 §3.1 的并集里没有任何处引用 QuickJSArray 类型，故本垫片只作包内实现，
 * 供 QuickJSContext.createNewJSArray()／getJSArray() 等返回 JSArray 时使用，不占公开 API 名额。
 */
class QuickJSArray extends QuickJSObject implements JSArray {

    QuickJSArray(QuickJSContext context, com.fongmi.quickjs.JSArray delegate) {
        super(context, delegate);
    }

    private com.fongmi.quickjs.JSArray arrayDelegate() {
        return (com.fongmi.quickjs.JSArray) delegate;
    }

    @Override
    public int length() {
        return arrayDelegate().length();
    }

    @Override
    public Object get(int index) {
        return wrapValue(context, arrayDelegate().get(index));
    }

    @Override
    public void set(Object value, int index) {
        arrayDelegate().set(unwrapValue(context, value), index);
    }
}
