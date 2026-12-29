package icu.xperia.music.plugins;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;

/** Перехваченный метод. Вместо него вызывается {@link #call}, а исходный доступен через {@link Call#proceed}. */
public final class Hook {
    /** Один вызов перехваченного метода. */
    public static final class Call {
        public final Member method;
        /** Объект, у которого вызвали метод; null у статических. */
        public final Object self;
        public final Object[] args;
        private final Hook hook;

        Call(Hook hook, Object self, Object[] args) {
            this.hook = hook;
            this.method = hook.target;
            this.self = self;
            this.args = args;
        }

        /** Выполняет исходный метод с текущими args. */
        public Object proceed() throws Throwable {
            Method original = hook.original;
            try {
                return original.invoke(self, args);
            } catch (InvocationTargetException e) {
                throw e.getCause() != null ? e.getCause() : e;
            }
        }
    }

    public interface Handler {
        Object handle(Call call) throws Throwable;
    }

    private static Boolean ready;

    /** Загружает библиотеку. false, если на этом телефоне перехват не работает. */
    public static synchronized boolean available() {
        if (ready == null) {
            try {
                System.loadLibrary("xhook");
                ready = started();
            } catch (Throwable e) {
                ready = false;
            }
        }
        return ready;
    }

    private final Member target;
    private final Handler handler;
    private final boolean isStatic;
    private final Class<?> result;
    private volatile Method original;

    private Hook(Member target, Handler handler) {
        this.target = target;
        this.handler = handler;
        this.isStatic = Modifier.isStatic(target.getModifiers());
        this.result = target instanceof Method ? ((Method) target).getReturnType() : void.class;
    }

    /** Ставит перехват. Второй на тот же метод ставить нельзя: сначала снять первый. */
    public static Hook install(Member target, Handler handler) {
        if (!available()) throw new UnsupportedOperationException("Перехват на этом телефоне не работает");
        if (!(target instanceof Method) && !(target instanceof Constructor)) throw new IllegalArgumentException("Нужен метод или конструктор");
        if (Modifier.isAbstract(target.getModifiers())) throw new IllegalArgumentException("У абстрактного метода нет кода: " + target);
        Hook hook = new Hook(target, handler);
        synchronized (Hook.class) {
            Method backup;
            try {
                backup = hook.hook(target, Hook.class.getDeclaredMethod("call", Object[].class));
            } catch (NoSuchMethodException e) {
                throw new IllegalStateException(e);
            }
            if (backup == null) throw new IllegalStateException("Не удалось перехватить " + target);
            backup.setAccessible(true);
            hook.original = backup;
        }
        return hook;
    }

    public synchronized boolean remove() { return unhook(target); }

    /** Нужен, если маленький метод уже встроен в вызывающий: тогда разбирается вызывающий. */
    public static boolean deoptimize(Member caller) { return available() && deopt(caller); }

    /** Сюда попадает каждый вызов перехваченного метода. Нулевой аргумент у нестатических это сам объект. */
    public Object call(Object[] all) throws Throwable {
        // Метод могли вызвать из другого потока раньше, чем install получил исходный
        if (original == null) synchronized (Hook.class) { if (original == null) throw new IllegalStateException("hook"); }
        Call call = new Call(this, isStatic ? null : all[0], isStatic ? all : Arrays.copyOfRange(all, 1, all.length));
        return fit(handler.handle(call));
    }

    /** Приводит ответ к типу метода: из Python число может прийти как Long или Double. */
    private Object fit(Object value) {
        if (result == void.class) return null;
        if (!result.isPrimitive()) return value;
        if (value == null) throw new NullPointerException(target.getName() + " должен вернуть " + result);
        if (value instanceof Number) {
            Number n = (Number) value;
            if (result == int.class) return n.intValue();
            if (result == long.class) return n.longValue();
            if (result == float.class) return n.floatValue();
            if (result == double.class) return n.doubleValue();
            if (result == short.class) return n.shortValue();
            if (result == byte.class) return n.byteValue();
        }
        return value;
    }

    private static native boolean started();
    private native Method hook(Member target, Method callback);
    private static native boolean unhook(Member target);
    private static native boolean deopt(Member method);
}
