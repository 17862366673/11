package org.noear.solon.core;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Bean 容器
 *
 * @author noear
 * @since 1.0
 */
public abstract class BeanContainer {
    // 按类型缓存的 BeanWrap（单个）
    protected final Map<Class<?>, BeanWrap> beanWrapsOfType = new ConcurrentHashMap<>();
    // 按名称缓存的 BeanWrap（单个）
    protected final Map<String, BeanWrap> beanWrapsOfName = new ConcurrentHashMap<>();
    // 按类型缓存的 BeanWrap 列表
    protected final Map<Class<?>, List<BeanWrap>> beanWrapsOfTypeList = new ConcurrentHashMap<>();
    // 所有 BeanWrap 集合
    protected final Set<BeanWrap> beanWrapSet = Collections.synchronizedSet(new LinkedHashSet<>());
    // 同步锁
    protected final ReentrantLock SYNC_LOCK = new ReentrantLock();

    /**
     * 注册 Bean（按名称和类型）
     */
    public void putWrap(Class<?> type, BeanWrap wrap) {
        // 注册到名称
        if (wrap.name() != null) {
            putWrap(wrap.name(), wrap);
        }

        // 注册到类型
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

        // 注册到类型列表
        putWrapToList(type, wrap);
    }

    /**
     * 注册 Bean（仅按名称）
     */
    public void putWrap(String name, BeanWrap wrap) {
        SYNC_LOCK.lock();
        try {
            beanWrapsOfName.put(name, wrap);
            beanWrapSet.add(wrap);
        } finally {
            SYNC_LOCK.unlock();
        }
    }

    /**
     * 注册 Bean 到类型列表
     */
    protected void putWrapToList(Class<?> type, BeanWrap wrap) {
        SYNC_LOCK.lock();
        try {
            List<BeanWrap> list = beanWrapsOfTypeList.computeIfAbsent(type, k -> new ArrayList<>());
            if (!list.contains(wrap)) {
                list.add(wrap);
            }
        } finally {
            SYNC_LOCK.unlock();
        }
    }

    /**
     * Bean 哈希发布（扩展点）
     */
    protected void beanHashPublish(Class<?> type, BeanWrap wrap) {
        // 扩展点，子类可以实现
    }

    /**
     * 获取 Bean（按类型）
     */
    public BeanWrap getWrap(Class<?> type) {
        return beanWrapsOfType.get(type);
    }

    /**
     * 获取 Bean（按名称）
     */
    public BeanWrap getWrap(String name) {
        return beanWrapsOfName.get(name);
    }

    /**
     * 获取 Bean 列表（按类型）
     */
    public List<BeanWrap> getWraps(Class<?> type) {
        List<BeanWrap> list = beanWrapsOfTypeList.get(type);
        return list != null ? Collections.unmodifiableList(list) : Collections.emptyList();
    }
}
