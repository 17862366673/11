package org.noear.solon.core;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;

// 定义一些测试接口和类
interface TestService {
    String getName();
}

class TestServiceImpl1 implements TestService {
    @Override
    public String getName() {
        return "impl1";
    }
}

class TestServiceImpl2 implements TestService {
    @Override
    public String getName() {
        return "impl2";
    }
}

class TestServiceImpl3 implements TestService {
    @Override
    public String getName() {
        return "impl3";
    }
}

// 具体的 BeanContainer 实现类
class ConcreteBeanContainer extends BeanContainer {
}

public class BeanContainerTest {

    @Test
    public void testIndexPriority() {
        BeanContainer container = new ConcreteBeanContainer();

        // 先注册 index 较低的 Bean
        BeanWrap wrap1 = new BeanWrap(new TestServiceImpl1(), 1);
        container.putWrap(TestService.class, wrap1);

        // 验证当前获取的是 wrap1
        assertEquals("impl1", ((TestService) container.getWrap(TestService.class).bean()).getName());

        // 再注册 index 较高的 Bean
        BeanWrap wrap2 = new BeanWrap(new TestServiceImpl2(), 2);
        container.putWrap(TestService.class, wrap2);

        // 验证现在获取的是 index 更高的 wrap2
        assertEquals("impl2", ((TestService) container.getWrap(TestService.class).bean()).getName());

        // 再注册 index 更低的 Bean，应该不会替换
        BeanWrap wrap3 = new BeanWrap(new TestServiceImpl3(), 0);
        container.putWrap(TestService.class, wrap3);

        // 验证仍然是 wrap2
        assertEquals("impl2", ((TestService) container.getWrap(TestService.class).bean()).getName());
    }

    @Test
    public void testNameInjection() {
        BeanContainer container = new ConcreteBeanContainer();

        BeanWrap wrap1 = new BeanWrap("service1", new TestServiceImpl1(), 1);
        container.putWrap(TestService.class, wrap1);

        BeanWrap wrap2 = new BeanWrap("service2", new TestServiceImpl2(), 2);
        container.putWrap(TestService.class, wrap2);

        // 验证按名称获取仍然正确
        assertEquals("impl1", ((TestService) container.getWrap("service1").bean()).getName());
        assertEquals("impl2", ((TestService) container.getWrap("service2").bean()).getName());
    }

    @Test
    public void testListInjection() {
        BeanContainer container = new ConcreteBeanContainer();

        BeanWrap wrap1 = new BeanWrap(new TestServiceImpl1(), 1);
        container.putWrap(TestService.class, wrap1);

        BeanWrap wrap2 = new BeanWrap(new TestServiceImpl2(), 2);
        container.putWrap(TestService.class, wrap2);

        BeanWrap wrap3 = new BeanWrap(new TestServiceImpl3(), 0);
        container.putWrap(TestService.class, wrap3);

        // 验证列表注入行为不变，包含所有注册的 Bean
        List<BeanWrap> wraps = container.getWraps(TestService.class);
        assertEquals(3, wraps.size());
        // 验证列表中包含所有 Bean
        assertTrue(wraps.stream().anyMatch(w -> ((TestService) w.bean()).getName().equals("impl1")));
        assertTrue(wraps.stream().anyMatch(w -> ((TestService) w.bean()).getName().equals("impl2")));
        assertTrue(wraps.stream().anyMatch(w -> ((TestService) w.bean()).getName().equals("impl3")));
    }
}
