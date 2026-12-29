package icu.xperia.music.plugins

import com.chaquo.python.PyException
import com.chaquo.python.PyObject
import icu.xperia.music.App
import java.lang.reflect.Constructor
import java.lang.reflect.Member
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.CopyOnWriteArrayList

/** Один вызов перехваченного метода глазами плагина. */
class HookCall internal constructor(@JvmField val self: Any?, @JvmField val args: Array<Any?>, @JvmField val method: String, private val types: Array<Class<*>>, private val next: (Array<Any?>) -> Any?) {
    internal var done = false
    internal var answer: Any? = null
    internal var failure: Throwable? = null

    /** Выполнить исходный метод (или следующий плагин) с текущими args. */
    fun proceed(): Any? {
        done = true
        failure = null
        try {
            answer = next(Array(args.size) { fit(args[it], types[it]) })
            return answer
        } catch (e: Throwable) {
            failure = e
            throw e
        }
    }

    internal companion object {
        /** Из Python целые приходят как Long, дробные как Double: приводим к тому, что ждёт метод. */
        fun fit(value: Any?, type: Class<*>): Any? = if (value !is Number) value else when (type) {
            Int::class.javaPrimitiveType, Int::class.javaObjectType -> value.toInt()
            Long::class.javaPrimitiveType, Long::class.javaObjectType -> value.toLong()
            Float::class.javaPrimitiveType, Float::class.javaObjectType -> value.toFloat()
            Double::class.javaPrimitiveType, Double::class.javaObjectType -> value.toDouble()
            Short::class.javaPrimitiveType, Short::class.javaObjectType -> value.toShort()
            Byte::class.javaPrimitiveType, Byte::class.javaObjectType -> value.toByte()
            else -> value
        }
    }
}

/** Перехваты плагинов. На один метод могут претендовать несколько: последний получает вызов первым, дальше по цепочке. */
object Hooks {
    private class Entry(val plugin: String, val handler: PyObject) {
        /** Плагин внутри обработчика вызвал тот же метод: второй раз его не спрашиваем, иначе это бесконечный круг. */
        val busy = ThreadLocal<Boolean>()
        @Volatile var errors = 0
    }

    private class Point(val types: Array<Class<*>>, val result: Class<*>) {
        val entries = CopyOnWriteArrayList<Entry>()
        lateinit var hook: Hook
    }

    /** То, что получает плагин. */
    class Handle internal constructor(private val undo: () -> Unit) { fun remove() = undo() }

    private val points = HashMap<Member, Point>()

    fun add(plugin: String, className: String, name: String, args: String?, handler: PyObject): Handle {
        val found = members(className, name).filter { args == null || typesOf(it).joinToString(",") { t -> t.name } == args.replace(" ", "") }
        require(found.isNotEmpty()) { "Нет метода $name(${args.orEmpty()}) с кодом в $className" }
        val entry = Entry(plugin, handler)
        val added = ArrayList<Member>()
        synchronized(points) {
            try {
                for (m in found) {
                    val point = points.getOrPut(m) {
                        Point(typesOf(m), (m as? Method)?.returnType ?: Void.TYPE).also { p -> p.hook = Hook.install(m) { call -> run(p, m.name, p.entries.toList(), call.self, call.args) { a -> a.copyInto(call.args); call.proceed() } } }
                    }
                    point.entries.add(0, entry)
                    added += m
                }
            } catch (e: Throwable) { added.forEach { drop(it, entry) }; throw e }
        }
        return Handle { synchronized(points) { added.forEach { drop(it, entry) } } }
    }

    fun removeAll(plugin: String) = synchronized(points) {
        for (m in points.keys.toList()) points[m]!!.entries.filter { it.plugin == plugin }.forEach { drop(m, it) }
    }

    private fun drop(m: Member, entry: Entry) {
        val point = points[m] ?: return
        point.entries.remove(entry)
        if (point.entries.isEmpty()) { point.hook.remove(); points.remove(m) }
    }

    fun deoptimize(className: String, name: String) = members(className, name).map { Hook.deoptimize(it) }.any { it }

    private fun typesOf(m: Member): Array<Class<*>> = if (m is Method) m.parameterTypes else (m as Constructor<*>).parameterTypes

    private fun members(className: String, name: String): List<Member> {
        require(!className.startsWith("icu.xperia.music.plugins.") && !className.startsWith("com.chaquo.") && !className.startsWith("java.lang.reflect.")) { "$className перехватывать нельзя: через него работают сами плагины" }
        var c: Class<*>? = Class.forName(className, true, App::class.java.classLoader)
        if (name == "<init>") return c!!.declaredConstructors.toList()
        while (c != null) {
            // Метод может быть описан не в самом классе, а у его родителя
            val own = c.declaredMethods.filter { it.name == name && !Modifier.isAbstract(it.modifiers) }
            if (own.isNotEmpty()) return own.filterNot { it.isBridge }.ifEmpty { own }
            c = c.superclass
        }
        return emptyList()
    }

    private fun run(point: Point, name: String, left: List<Entry>, self: Any?, args: Array<Any?>, original: (Array<Any?>) -> Any?): Any? {
        val entry = left.firstOrNull() ?: return original(args)
        val rest = left.drop(1)
        if (entry.busy.get() == true) return run(point, name, rest, self, args, original)
        val call = HookCall(self, args.copyOf(), name, point.types) { a ->
            entry.busy.set(false)
            try { run(point, name, rest, self, a, original) } finally { entry.busy.set(true) }
        }
        entry.busy.set(true)
        try {
            val answer = entry.handler.call(call)?.let { if (point.result == Void.TYPE) null else it.toJava(if (point.result.isPrimitive) Any::class.java else point.result) }
            check(answer != null || !point.result.isPrimitive || point.result == Void.TYPE) { "метод должен вернуть ${point.result}, а плагин вернул None" }
            return HookCall.fit(answer, point.result)
        } catch (e: Throwable) {
            // Ошибка самого метода уходит туда, где её ждут
            call.failure?.let { throw it }
            if (e !is PyException && e !is ClassCastException && e !is IllegalStateException) throw e
            entry.errors++
            if (entry.errors <= 3) PluginHost.log(entry.plugin, "Ошибка в перехвате $name: ${e.message}")
            if (entry.errors == 20) { PluginHost.log(entry.plugin, "Перехват $name отключён: слишком много ошибок"); point.entries.remove(entry) }
            return if (call.done) call.answer else run(point, name, rest, self, args, original)
        } finally { entry.busy.remove() }
    }
}
