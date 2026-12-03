package android.content
interface SharedPreferences {
    fun getString(key:String, default:String?):String?
    fun getLong(key:String, default:Long):Long
    fun getBoolean(key:String, default:Boolean):Boolean
    val all: Map<String, Any>
    fun edit():Editor
    interface Editor {
        fun putString(key:String, value:String?):Editor
        fun putLong(key:String, value:Long):Editor
        fun putBoolean(key:String, value:Boolean):Editor
        fun clear():Editor
        fun remove(key:String):Editor
        fun apply()
        fun commit():Boolean
    }
}
class MemoryPrefs: SharedPreferences {
    val map=linkedMapOf<String,Any>()
    override fun getString(key:String, default:String?)=map[key] as? String ?: default
    override fun getLong(key:String, default:Long)=map[key] as? Long ?: default
    override fun getBoolean(key:String, default:Boolean)=map[key] as? Boolean ?: default
    override val all: Map<String, Any> get()=map.toMap()
    override fun edit():SharedPreferences.Editor=object:SharedPreferences.Editor {
        val updated=map.toMutableMap()
        override fun putString(key:String, value:String?):SharedPreferences.Editor {if(value!=null) updated[key]=value else updated.remove(key);return this}
        override fun putLong(key:String, value:Long):SharedPreferences.Editor {updated[key]=value;return this}
        override fun putBoolean(key:String, value:Boolean):SharedPreferences.Editor {updated[key]=value;return this}
        override fun clear():SharedPreferences.Editor {updated.clear();return this}
        override fun remove(key:String):SharedPreferences.Editor {updated.remove(key);return this}
        override fun apply() {commit()}
        override fun commit():Boolean {map.clear();map.putAll(updated);return true}
    }
}
class Resources {
    fun getIdentifier(name:String, type:String, packageName:String):Int = when(name) {
        "full_screen_action_button" -> 809
        "full_screen_action_button_v2" -> 810
        "full_screen_action_button_v3" -> 811
        else -> 0
    }
}
open class Context {
    val applicationInfo=android.content.pm.ApplicationInfo()
    val packageName="com.phoenix.read.oversea.gp"
    val resources=Resources()
    open val applicationContext:Context? get()=this
    val prefs=linkedMapOf<String,MemoryPrefs>()
    fun getSharedPreferences(name:String, mode:Int)=prefs.getOrPut(name) {MemoryPrefs()}
    companion object {const val MODE_PRIVATE=0}
}
