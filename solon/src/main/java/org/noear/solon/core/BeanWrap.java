package org.noear.solon.core;

/**
 * Bean 包装类
 *
 * @author noear
 * @since 1.0
 */
public class BeanWrap {
    private final String name;
    private final Object bean;
    private final int index;

    public BeanWrap(String name, Object bean, int index) {
        this.name = name;
        this.bean = bean;
        this.index = index;
    }

    public BeanWrap(Object bean, int index) {
        this(null, bean, index);
    }

    public String name() {
        return name;
    }

    public Object bean() {
        return bean;
    }

    public int index() {
        return index;
    }
}
