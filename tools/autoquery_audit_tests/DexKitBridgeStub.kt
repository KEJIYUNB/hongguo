package org.luckypray.dexkit
object DexKitCacheBridge {
    var idleTimeoutMillis=0L
    enum class CacheFailurePolicy {QUERY_ONLY}
    class CachePolicy(val enabled:Boolean,val policy:CacheFailurePolicy)
    var cachePolicy=CachePolicy(true, CacheFailurePolicy.QUERY_ONLY)
    var initializationFailure:Throwable?=null
    var initializedCache:Cache?=null
    var initCalls=0
    fun init(cache:Cache) {
        initCalls++
        initializationFailure?.let {throw it}
        initializedCache=cache
    }
    fun clearAllCache() {}
    interface Cache {
        fun getString(key:String,default:String?):String?
        fun putString(key:String,value:String)
        fun getStringList(key:String,default:List<String>?):List<String>?
        fun putStringList(key:String,value:List<String>)
        fun remove(key:String)
        fun getAllKeys():Collection<String>
        fun clearAll()
    }
}
