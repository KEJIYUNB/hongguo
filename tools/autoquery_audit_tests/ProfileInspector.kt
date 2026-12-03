package xyz.kejiyu.hongguo.hooks
object ProfileInspector {
    fun load(name:String,loader:ClassLoader):Class<*>?=runCatching {Class.forName(name,false,loader)}.getOrNull()
    fun allMethods(clazz:Class<*>):List<java.lang.reflect.Method> {
        val result=linkedMapOf<String,java.lang.reflect.Method>();var type:Class<*>?=clazz
        repeat(5) {val c=type;if(c!=null){c.declaredMethods.forEach {result.putIfAbsent(it.name+it.parameterTypes.joinToString(),it)};type=c.superclass}}
        return result.values.toList()
    }
    fun fields(clazz: Class<*>): List<java.lang.reflect.Field> {
        val result = mutableListOf<java.lang.reflect.Field>()
        var type: Class<*>? = clazz
        repeat(4) { val c=type; if(c!=null) {result += c.declaredFields; type=c.superclass} }
        return result
    }
}
