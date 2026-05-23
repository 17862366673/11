package org.noear.solon.core;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BeanContainerPutWrapTest {
    @Test
    void shouldPreferHigherIndexBeanForType() {
        AppContext context = new AppContext(new Props());
        BeanWrap low = wrap(context, new LowRankService(), 1);
        BeanWrap high = wrap(context, new HighRankService(), 10);

        context.putWrap(Service.class, low);
        context.putWrap(Service.class, high);

        assertSame(high, context.getWrap(Service.class));
    }

    @Test
    void shouldKeepFirstTypeBeanWhenNewBeanIndexIsNotHigher() {
        AppContext context = new AppContext(new Props());
        BeanWrap first = wrap(context, new LowRankService(), 10);
        BeanWrap second = wrap(context, new HighRankService(), 10);

        context.putWrap(Service.class, first);
        context.putWrap(Service.class, second);

        assertSame(first, context.getWrap(Service.class));
    }

    @Test
    void shouldKeepNameRegistrationUnaffected() {
        AppContext context = new AppContext(new Props());
        BeanWrap low = wrap(context, new LowRankService(), 1);
        BeanWrap high = wrap(context, new HighRankService(), 10);

        context.putWrap("lowService", low);
        context.putWrap("highService", high);

        assertSame(low, context.getWrap("lowService"));
        assertSame(high, context.getWrap("highService"));
    }

    @Test
    void shouldKeepListInjectionUnaffected() {
        AppContext context = new AppContext(new Props());
        BeanWrap low = wrap(context, new LowRankService(), 1);
        BeanWrap high = wrap(context, new HighRankService(), 10);

        context.putWrap(Service.class, low);
        context.putWrap(Service.class, high);

        List<BeanWrap> wraps = context.getWrapsOfType(Service.class);
        assertEquals(2, wraps.size());
        assertTrue(wraps.contains(low));
        assertTrue(wraps.contains(high));
    }

    @Test
    void shouldReplaceTypeMappingWhenHigherIndexBeanRegisteredLater() {
        AppContext context = new AppContext(new Props());
        BeanWrap low = wrap(context, new LowRankService(), 1);
        BeanWrap mid = wrap(context, new MidRankService(), 5);
        BeanWrap high = wrap(context, new HighRankService(), 10);

        context.putWrap(Service.class, low);
        assertSame(low, context.getWrap(Service.class));

        context.putWrap(Service.class, mid);
        assertSame(mid, context.getWrap(Service.class));

        context.putWrap(Service.class, high);
        assertSame(high, context.getWrap(Service.class));
    }

    @Test
    void shouldNotReplaceWhenLowerIndexBeanRegisteredLater() {
        AppContext context = new AppContext(new Props());
        BeanWrap high = wrap(context, new HighRankService(), 10);
        BeanWrap low = wrap(context, new LowRankService(), 1);

        context.putWrap(Service.class, high);
        assertSame(high, context.getWrap(Service.class));

        context.putWrap(Service.class, low);
        assertSame(high, context.getWrap(Service.class));
    }

    @Test
    void shouldCombineNameAndTypeRegistrationCorrectly() {
        AppContext context = new AppContext(new Props());
        BeanWrap low = wrap(context, new LowRankService(), 1);
        BeanWrap high = wrap(context, new HighRankService(), 10);

        context.putWrap("lowService", low);
        context.putWrap("highService", high);
        context.putWrap(Service.class, low);
        context.putWrap(Service.class, high);

        assertSame(low, context.getWrap("lowService"));
        assertSame(high, context.getWrap("highService"));
        assertSame(high, context.getWrap(Service.class));

        List<BeanWrap> wraps = context.getWrapsOfType(Service.class);
        assertEquals(2, wraps.size());
        assertTrue(wraps.contains(low));
        assertTrue(wraps.contains(high));
    }

    private BeanWrap wrap(AppContext context, Service service, int index) {
        BeanWrap bw = new BeanWrap(context, service.getClass(), service);
        bw.indexSet(index);
        return bw;
    }

    interface Service {
    }

    static class LowRankService implements Service {
    }

    static class MidRankService implements Service {
    }

    static class HighRankService implements Service {
    }
}
