/*
 * Copyright 2017-2025 noear.org and authors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.noear.solon.core;

import org.noear.solon.Solon;
import org.noear.solon.SolonApp;
import org.noear.solon.Utils;
import org.noear.solon.annotation.Around;
import org.noear.solon.annotation.Inject;
import org.noear.solon.core.aspect.Interceptor;
import org.noear.solon.core.aspect.InterceptorEntity;
import org.noear.solon.core.exception.InjectionException;
import org.noear.solon.core.runtime.AotCollector;
import org.noear.solon.core.util.*;

import java.io.Closeable;
import java.lang.annotation.Annotation;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.*;

/**
 * Bean 容器，提供注册及关系映射管理（不直接使用；作为AppContext的基类）
 *
 * @author noear
 * @since 1.0
 * @since 3.0
 * */
public abstract class BeanContainer {
    //应用
    private final SolonApp app;
    //属性
    private final Props props;
    //类加载器（热插拨时，会有独立的类加载器）
    private final ClassLoader classLoader;
    //附件
    private Map<Class<?>, Object> attachs = new ConcurrentHashMap<>();
    //AOT收集器
    private final AotCollector aot = new AotCollector();
    //同步锁
    protected final ReentrantLock SYNC_LOCK = new ReentrantLock();

    public BeanContainer(SolonApp app, ClassLoader classLoader, Props props) {
        this.app = app;
        this.classLoader = classLoader;
        this.props = props;
    }

    public SolonApp app() {
        return app;
    }

    /**
     * 获取属性（写法上，更接近 Solon.cfg()）
     */
    public Props cfg() {
        if (props == null) {
            return Solon.cfg();
        } else {
            return props;
        }
    }

    public AotCollector aot() {
        return aot;
    }

    /**
     * 附件获取
     *
     * @since 2.9
     */
    public <T> T attachGet(Class<T> clz) {
        return (T) attachs.get(clz);
    }

    /**
     * 附件设置
     *
     * @since 2.9
     */
    public <T> void attachSet(Class<T> clz, T val) {
        attachs.put(clz, val);
    }

    /**
     * 附件
     *
     * @since 2.9
     */
    public <T> T attachOf(Class<T> clz, Supplier<T> supplier) {
        return (T) attachs.computeIfAbsent(clz, k -> {
            T tmp = supplier.get();
            wrapAndPut(k, tmp);
            return tmp;
        });
    }

    /**
     * 获取类加载器
     */
    public ClassLoader getClassLoader() {
        if (classLoader == null) {
            return AppClassLoader.global();
        } else {
            return classLoader;
        }
    }

    //////////////////////////
    //
    // 容器存储
    //
    /////////////////////////

    /**
     * bean包装库
     */
    private final Map<Class<?>, BeanWrap> beanWrapsOfType = new HashMap<>();
    private final Map<String, BeanWrap> beanWrapsOfName = new HashMap<>();
    private final Set<BeanWrap> beanWrapSet = new HashSet<>();

    /**
     * for Aot
     */
    //启动时写入

    /**
     * bean 构建器
     */
    protected final Map<Class<?>, TypeMap<BeanBuilder<?>>> beanBuilders = new HashMap<>();

    /**
     * bean 注入器
     */
    protected final Map<Class<?>, TypeMap<BeanInjector<?>>> beanInjectors = new HashMap<>();

    /**
     * bean 提取器
     */
    protected final Map<Class<?>, BeanExtractor<?>> beanExtractors = new HashMap<>();

    /**
     * bean 拦截器
     */
    protected final Map<Class<?>, InterceptorEntity> beanInterceptors = new HashMap<>();

    /**
     * bean name hash 订阅者
     */
    private final Map<Object, Set<Consumer<BeanWrap>>> beanHashSubscribersOfName = new HashMap<>();

    /**
     * bean type hash 订阅者
     */
    private final Map<Object, Set<Consumer<BeanWrap>>> beanHashSubscribersOfType = new HashMap<>();

    /**
     * bean base type 订阅者
     */
    private final List<RankEntity<Consumer<BeanWrap>>> beanBaseSubscribersOfType = new ArrayList<>();

    public void clear() {
        beanWrapsOfType.clear();
        beanWrapsOfName.clear();
        beanWrapSet.clear();
        attachs.clear();
        aot.clear();
    }

    /**
     * 容器能力制复到另一个容器
     */
    public void copyTo(BeanContainer container) {
        beanBuilders.forEach((k, v) -> {
            container.beanBuilders.putIfAbsent(k, v);
        });
        beanInjectors.forEach((k, v) -> {
            container.beanInjectors.putIfAbsent(k, v);
        });
        beanInterceptors.forEach((k, v) -> {
            container.beanInterceptors.putIfAbsent(k, v);
        });
        beanExtractors.forEach((k, v) -> {
            container.beanExtractors.putIfAbsent(k, v);
        });
    }

    //bean builder, injector, extractor

    /**
     * 添加构建处理
     */
    public <T extends Annotation> void beanBuilderAdd(Class<T> annoClz, BeanBuilder<T> builder) {
        TypeMap<BeanBuilder<?>> tmp = beanBuilders.computeIfAbsent(annoClz, k -> new TypeMap<>());
        tmp.def(builder);
    }

    /**
     * 添加分类构建处理
     */
    public <T extends Annotation> void beanBuilderAdd(Class<T> annoClz, Class<?> targetClz, BeanBuilder<T> builder) {
        TypeMap<BeanBuilder<?>> tmp = beanBuilders.computeIfAbsent(annoClz, k -> new TypeMap<>());
        tmp.put(targetClz, builder);
    }

    /**
     * 添加注入处理
     */
    public <T extends Annotation> void beanInjectorAdd(Class<T> annoClz, BeanInjector<T> injector) {
        TypeMap<BeanInjector<?>> tmp = beanInjectors.computeIfAbsent(annoClz, k -> new TypeMap<>());
        tmp.def(injector);
    }

    /**
     * 添加分类注入处理
     */
    public <T extends Annotation> void beanInjectorAdd(Class<T> annoClz, Class<?> targetClz, BeanInjector<T> injector) {
        TypeMap<BeanInjector<?>> tmp = beanInjectors.computeIfAbsent(annoClz, k -> new TypeMap<>());
        tmp.put(targetClz, injector);
    }

    /**
     * 添加提取处理
     */
    public <T extends Annotation> void beanExtractorAdd(Class<T> annoClz, BeanExtractor<T> extractor) {
        beanExtractors.put(annoClz, extractor);
    }

    /**
     * 是否有提取处理
     */
    public boolean beanExtractorHas(Class<? extends Annotation> annoClz) {
        return beanExtractors.containsKey(annoClz);
    }

    /**
     * 添加拦截处理
     */
    public <T extends Annotation> void beanInterceptorAdd(Class<T> annoClz, Interceptor interceptor, int index) {
        beanInterceptors.put(annoClz, new InterceptorEntity(index, interceptor));
    }

    /**
     * 添加拦截处理
     */
    public <T extends Annotation> void beanInterceptorAdd(Class<T> annoClz, Interceptor interceptor) {
        beanInterceptorAdd(annoClz, interceptor, 0);
    }

    /**
     * 获取拦截处理
     */
    public <T extends Annotation> InterceptorEntity beanInterceptorGet(Class<T> annoClz) {
        return beanInterceptors.get(annoClz);
    }

    /**
     * 是否有拦截处理
     */
    public boolean beanInterceptorHas(AnnotatedElement ae) {
        for (Annotation a : ae.getAnnotations()) {
            if (beanInterceptorHas(a)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 是否有拦截处理
     */
    public boolean beanInterceptorHas(Annotation a) {
        return beanInterceptors.containsKey(a.annotationType())
                || a.annotationType().isAnnotationPresent(Around.class)
                || a.annotationType().equals(Around.class);
    }

    //////////////////////////
    //
    // bean 对内通知体系
    //
    /// //////////////////////

    private Map<Object, Set<Consumer<BeanWrap>>> getBeanHashSubscribers(Object nameOrType) {
        if (nameOrType instanceof String) {
            return beanHashSubscribersOfName;
        } else {
            return beanHashSubscribersOfType;
        }
    }

    /**
     * bean hash 订阅
     */
    protected void beanHashSubscribe(Object nameOrType, Consumer<BeanWrap> callback) {
        if (nameOrType != null) {
            SYNC_LOCK.lock();
            try {
                Set<Consumer<BeanWrap>> tmp = getBeanHashSubscribers(nameOrType)
                        .computeIfAbsent(nameOrType, k -> new LinkedHashSet<>());
                tmp.add(callback);
            } finally {
                SYNC_LOCK.unlock();
            }
        }
    }

    /**
     * bean base type 订阅
     */
    protected void beanBaseSubscribe(Consumer<BeanWrap> callback, int index) {
        SYNC_LOCK.lock();
        try {
            beanBaseSubscribersOfType.add(new RankEntity<>(callback, index));
            if (index < 0) {
                Collections.sort(beanBaseSubscribersOfType);
            }
        } finally {
            SYNC_LOCK.unlock();
        }
    }

    /**
     * bean hash 发布（通知外部订阅者）
     */
    protected void beanHashPublish(Object nameOrType, BeanWrap wrap) {
        if (wrap.raw() == null) {
            return;
        }
        SYNC_LOCK.lock();
        try {
            Set<Consumer<BeanWrap>> tmp = getBeanHashSubscribers(nameOrType).get(nameOrType);
            if (tmp != null) {
                for (Consumer<BeanWrap> s1 : tmp) {
                    s1.accept(wrap);
                }
            }
        } finally {
            SYNC_LOCK.unlock();
        }
    }

    /**
     * bean base type 发布（通知外部订阅者）
     *
     * @since 3.0
     */
    protected void beanBasePublish(BeanWrap wrap) {
        SYNC_LOCK.lock();
        try {
            for (RankEntity<Consumer<BeanWrap>> s1 : beanBaseSubscribersOfType) {
                s1.target.accept(wrap);
            }
        } finally {
            SYNC_LOCK.unlock();
        }
    }

    /**
     * bean 发布，触发基类订阅
     *
     * @since 3.0
     */
    public void beanPublish(BeanWrap wrap) {
        beanBasePublish(wrap);
    }

    /**
     * wrap 发布，触发基类订阅
     *
     * @deprecated 3.0 {@link #beanPublish(BeanWrap)}
     */
    @Deprecated
    public void wrapPublish(BeanWrap wrap) {
        beanBasePublish(wrap);
    }

    /**
     * 删除 bean 包装
     */
    public void removeWrap(String name) {
        if (Utils.isNotEmpty(name)) {
            SYNC_LOCK.lock();
            try {
                BeanWrap bw = beanWrapsOfName.remove(name);
                if (bw != null) {
                    beanWrapSet.remove(bw);
                }
            } finally {
                SYNC_LOCK.unlock();
            }
        }
    }

    /**
     * 删除 bean 包装
     */
    public void removeWrap(Class<?> type) {
        if (type != null) {
            SYNC_LOCK.lock();
            try {
                BeanWrap bw = beanWrapsOfType.remove(type);
                if (bw != null) {
                    beanWrapSet.remove(bw);
                }
            } finally {
                SYNC_LOCK.unlock();
            }
        }
    }

    /**
     * 存入bean库（存入成功会进行通知）
     *
     * @param wrap 如果raw为null，拒绝注册
     */
    public void putWrap(String name, BeanWrap wrap) {
        if (Utils.isNotEmpty(name) && wrap.raw() != null) {
            SYNC_LOCK.lock();
            try {
                if (beanWrapsOfName.containsKey(name) == false) {
                    beanWrapsOfName.put(name, wrap);
                    beanWrapSet.add(wrap);
                    beanHashPublish(name, wrap);
                }
            } finally {
                SYNC_LOCK.unlock();
            }
        }
    }

    /**
     * 存入到bean库（存入成功会进行通知）
     *
     * 当同一 type 已有注册时，若新 wrap 的 index 更高则替换，否则保留已有注册。
     * index 相同时，保留先注册的 Bean（先注册先占位）。
     *
     * @param wrap 如果raw为null，拒绝注册
     */
    public void putWrap(Class<?> type, BeanWrap wrap) {
        if (type != null && wrap.raw() != null) {
            SYNC_LOCK.lock();
            try {
                BeanWrap existing = beanWrapsOfType.get(type);

                if (existing == null || wrap.index() > existing.index()) {
                    beanWrapsOfType.put(type, wrap);
                    beanWrapSet.add(wrap);
                    beanHashPublish(type, wrap);
                }
            } finally {
                SYNC_LOCK.unlock();
            }
        }
    }

    public boolean hasWrap(Object nameOrType) {
        return getWrap(nameOrType) != null;
    }

    /**
     * 获取一个bean包装
     */
    public BeanWrap getWrap(Object nameOrType) {
        if (nameOrType instanceof String) {
            return beanWrapsOfName.get(nameOrType);
        } else {
            return beanWrapsOfType.get(nameOrType);
        }
    }

    /**
     * 获取一个bean包装列表
     */
    public List<BeanWrap> getWrapsOfType(Class<?> baseType) {
        return beanFind(bw -> baseType.isAssignableFrom(bw.rawClz()));
    }

    /**
     * 异步获取一个bean包装
     */
    public void getWrapAsync(Object nameOrType, Consumer<BeanWrap> callback) {
        BeanWrap bw = getWrap(nameOrType);
        if (bw == null || bw.raw() == null) {
            beanHashSubscribe(nameOrType, callback);
        } else {
            callback.accept(bw);
        }
    }

    /**
     * 订阅某类型的 bean 包装
     */
    public void subWrapsOfType(Class<?> baseType, Consumer<BeanWrap> callback) {
        subWrapsOfType(baseType, callback, 0);
    }

    /**
     * 订阅某类型的 bean 包装
     */
    public void subWrapsOfType(Class<?> baseType, Consumer<BeanWrap> callback, int index) {
        subWrapsOfType(baseType, null, callback, index);
    }

    /**
     * 订阅某类型的 bean 包装
     */
    public void subWrapsOfType(Class<?> baseType, ParameterizedType genericType, Consumer<BeanWrap> callback) {
        subWrapsOfType(baseType, genericType, callback, 0);
    }

    /**
     * 订阅某类型的 bean 包装
     */
    public void subWrapsOfType(Class<?> baseType, ParameterizedType genericType, Consumer<BeanWrap> callback, int index) {
        beanForeach(bw -> {
            if (baseType.isAssignableFrom(bw.rawClz()) && bw.isNullOrGenericFrom(genericType)) {
                callback.accept(bw);
            }
        });

        beanBaseSubscribe(bw -> {
            if (baseType.isAssignableFrom(bw.rawClz()) && bw.isNullOrGenericFrom(genericType)) {
                callback.accept(bw);
            }
        }, index);
    }

    //////////////////////////
    //
    // bean 查找
    //
    /////////////////////////

    /**
     * 遍历 bean 包装
     */
    public void beanForeach(Consumer<BeanWrap> action) {
        SYNC_LOCK.lock();
        try {
            for (BeanWrap bw : beanWrapSet) {
                action.accept(bw);
            }
        } finally {
            SYNC_LOCK.unlock();
        }
    }

    /**
     * 查找 bean 包装
     */
    public List<BeanWrap> beanFind(Predicate<BeanWrap> test) {
        List<BeanWrap> list = new ArrayList<>();
        SYNC_LOCK.lock();
        try {
            for (BeanWrap bw : beanWrapSet) {
                if (test.test(bw)) {
                    list.add(bw);
                }
            }
        } finally {
            SYNC_LOCK.unlock();
        }
        return list;
    }

    /**
     * 获取某类型的 bean
     */
    public <T> T getBean(Class<T> type) {
        BeanWrap bw = getWrap(type);
        if (bw == null) {
            return null;
        } else {
            return bw.get();
        }
    }

    /**
     * 获取某类型的 bean
     */
    public <T> T getBean(Class<T> type, ParameterizedType genericType) {
        BeanWrap bw = getWrap(type);
        if (bw == null) {
            return null;
        } else {
            if (bw.isNullOrGenericFrom(genericType)) {
                return bw.get();
            } else {
                return null;
            }
        }
    }

    /**
     * 获取某名称的 bean
     */
    public <T> T getBean(String name) {
        BeanWrap bw = getWrap(name);
        if (bw == null) {
            return null;
        } else {
            return (T) bw.get();
        }
    }

    /**
     * 获取某类型的 bean 列表
     */
    public <T> List<T> getBeansOfType(Class<T> type) {
        return getBeansOfType(type, null);
    }

    /**
     * 获取某类型的 bean 列表
     */
    public <T> List<T> getBeansOfType(Class<T> type, ParameterizedType genericType) {
        List<BeanWrap> bwList = getWrapsOfType(type);
        List<T> list = new ArrayList<>();

        for (BeanWrap bw : bwList) {
            if (bw.isNullOrGenericFrom(genericType)) {
                list.add(bw.get());
            }
        }

        return list;
    }

    /**
     * 获取某类型的 bean map
     */
    public <T> Map<String, T> getBeansMapOfType(Class<T> type) {
        return getBeansMapOfType(type, null);
    }

    /**
     * 获取某类型的 bean map
     */
    public <T> Map<String, T> getBeansMapOfType(Class<T> type, ParameterizedType genericType) {
        Map<String, T> map = new HashMap<>();

        beanForeach(bw -> {
            if (type.isAssignableFrom(bw.rawClz()) && bw.isNullOrGenericFrom(genericType)) {
                if (Utils.isNotEmpty(bw.name())) {
                    map.put(bw.name(), (T) bw.get());
                }
            }
        });

        return map;
    }

    /**
     * 异步获取 bean
     */
    public <T> void getBeanAsync(Class<T> type, Consumer<T> callback) {
        getWrapAsync(type, bw -> callback.accept(bw.get()));
    }

    /**
     * 异步获取 bean
     */
    public <T> void getBeanAsync(String name, Consumer<T> callback) {
        getWrapAsync(name, bw -> callback.accept((T) bw.get()));
    }

    /**
     * 是否有某类型的 bean
     */
    public boolean hasBean(Class<?> type) {
        return hasWrap(type);
    }

    //////////////////////////
    //
    // bean 注册
    //
    /////////////////////////

    /**
     * 包装并注册 bean
     */
    public BeanWrap wrapAndPut(Class<?> type, Object raw) {
        return wrapAndPut(type, raw, null, false);
    }

    /**
     * 包装并注册 bean
     */
    public BeanWrap wrapAndPut(Class<?> type, Object raw, String name, boolean typed) {
        BeanWrap bw = wrapCreate(type, raw, name, typed);
        putWrap(bw);
        return bw;
    }

    protected BeanWrap wrapCreate(Class<?> type, Object bean, String name, boolean typed) {
        return new BeanWrap(null, type, bean, name, typed);
    }

    /**
     * 存入到bean库
     */
    public void putWrap(BeanWrap wrap) {
        if (wrap == null) {
            return;
        }

        if (Utils.isNotEmpty(wrap.name())) {
            putWrap(wrap.name(), wrap);
        }

        if (wrap.typed()) {
            putWrap(wrap.clz(), wrap);
        }

        //支持基类和接口注册
        beanRegisterSupI(wrap.clz(), wrap);
    }

    /**
     * 注册到容器（基于clz）
     */
    protected void beanRegister(BeanWrap bw, String name, boolean typed) {
        if (Utils.isNotEmpty(name)) {
            putWrap(name, bw);
        }

        if (typed) {
            putWrap(bw.clz(), bw);
        }

        //支持基类和接口注册
        beanRegisterSupI(bw.clz(), bw);
    }

    /**
     * 注册基类和接口
     */
    protected void beanRegisterSupI(Class<?> clz, BeanWrap bw) {
        Class<?>[] ifs = clz.getInterfaces();
        if (ifs != null && ifs.length > 0) {
            for (Class<?> i : ifs) {
                if (i.isAssignableFrom(clz)) {
                    putWrap(i, bw);
                }
            }
        }

        Class<?> sup = clz.getSuperclass();
        if (sup != null && sup != Object.class) {
            putWrap(sup, bw);
        }
    }

    //////////////////////////
    //
    // bean 注入
    //
    /////////////////////////

    /**
     * 注入
     */
    public <T> T inject(T bean) {
        return beanInject(bean);
    }

    /**
     * 注入
     */
    public <T> T beanInject(T bean) {
        if (bean != null) {
            beanInjectDo(bean, bean.getClass());
        }
        return bean;
    }

    private <T> void beanInjectDo(T bean, Class<?> clz) {
        if (clz == null || clz == Object.class) {
            return;
        }

        Field[] fields = clz.getDeclaredFields();
        for (Field f : fields) {
            Inject anno = f.getAnnotation(Inject.class);
            if (anno != null) {
                beanInjectField(bean, f, anno);
            }
        }

        beanInjectDo(bean, clz.getSuperclass());
    }

    private <T> void beanInjectField(T bean, Field field, Inject anno) {
        try {
            field.setAccessible(true);
            Object val = beanGet(field.getType(), field.getName(), anno.value());
            if (val != null) {
                field.set(bean, val);
            } else if (anno.required()) {
                throw new InjectionException("Bean injection failed: " + field.getName());
            }
        } catch (InjectionException e) {
            throw e;
        } catch (Throwable e) {
            if (anno.required()) {
                throw new InjectionException("Bean injection failed: " + field.getName(), e);
            }
        }
    }

    protected Object beanGet(Class<?> type, String fieldName, String annoValue) {
        if (Utils.isNotEmpty(annoValue)) {
            return getBean(annoValue);
        } else {
            return getBean(type);
        }
    }

    protected void beanInject(VarHolder vh, String name, boolean required, boolean autoRefreshed) {
        if (Utils.isEmpty(name)) {
            if (vh.getType() != null) {
                getWrapAsync(vh.getType(), bw -> {
                    vh.setValue(bw::get);
                });
            }
        } else {
            getWrapAsync(name, bw -> {
                vh.setValue(bw::get);
            });
        }
    }

    //////////////////////////
    //
    // 生命周期
    //
    /////////////////////////

    private final Set<RankEntity<Lifecycle>> lifecycleSet = new HashSet<>();

    /**
     * 添加生命周期
     */
    public void lifecycle(int index, Lifecycle lifecycle) {
        SYNC_LOCK.lock();
        try {
            lifecycleSet.add(new RankEntity<>(lifecycle, index));
        } finally {
            SYNC_LOCK.unlock();
        }
    }

    /**
     * 获取生命周期列表
     */
    public Set<RankEntity<Lifecycle>> lifecycleSet() {
        return lifecycleSet;
    }
}
