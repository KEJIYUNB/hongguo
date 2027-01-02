from hook_sources import read_hooks
import argparse
import importlib.util
import os
from pathlib import Path
import subprocess
import tempfile
import zipfile


FILES = {
    'Platform.kt': '''package android.os
class Bundle
object SystemClock {var now=0L;fun uptimeMillis()=now;fun elapsedRealtimeNanos()=now*1_000_000L}
class Looper {companion object {private val main=Looper();fun getMainLooper()=main;fun myLooper()=main}}
class Handler {
 private data class Task(val time:Long,val action:Runnable)
 private val queue=ArrayList<Task>()
 fun post(task:Runnable){postDelayed(task,0)}
 fun postDelayed(task:Runnable,delay:Long){queue.add(Task(SystemClock.now+delay,task))}
 fun removeCallbacks(task:Runnable){queue.removeAll{it.action===task}}
 fun advance(time:Long){check(time>=SystemClock.now);var steps=0
  while(true){val next=queue.filter{it.time<=time}.minByOrNull{it.time}?:break
   check(++steps<1000);queue.remove(next);SystemClock.now=next.time;next.action.run()}
  SystemClock.now=time
 }
}
''',
    'Context.kt': '''package android.content
import android.database.ContentObserver
open class Context {
 companion object {const val SENSOR_SERVICE="sensor"}
 fun getSystemService(name:String):Any?=android.hardware.SensorManager.instance
 open val packageName:String get()=xyz.kejiyu.hongguo.hooks.Hooks.gPkg
 open val applicationContext:Context get()=this
 val contentResolver=Resolver()
}
class Resolver {
 var rotate=1
 val observers=ArrayList<ContentObserver>()
 fun registerContentObserver(uri:Any,descendants:Boolean,observer:ContentObserver){observers.add(observer)}
 fun unregisterContentObserver(observer:ContentObserver){observers.remove(observer)}
 fun rotation(value:Int){rotate=value;observers.toList().forEach{it.onChange(false)}}
}
class ComponentName(val className:String)
class Intent {
 var component:ComponentName?=kotlin.run { null }
 private val extras=HashMap<String,String>()
 fun putExtra(key:String,value:String){extras[key]=value}
 fun getStringExtra(key:String)=extras[key]
}
interface ComponentCallbacks {
 fun onConfigurationChanged(newConfig:android.content.res.Configuration)
 fun onLowMemory()
}
''',
    'Resources.kt': '''package android.content.res
class Configuration
''',
    'Application.kt': '''package android.app
import android.content.Context
import android.content.ComponentCallbacks
import android.os.Bundle
open class Application:Context() {
 val lifecycle=ArrayList<ActivityLifecycleCallbacks>()
 fun registerActivityLifecycleCallbacks(callback:ActivityLifecycleCallbacks){lifecycle.add(callback)}
 val componentCallbacks=ArrayList<ComponentCallbacks>()
 fun registerComponentCallbacks(callback:ComponentCallbacks){componentCallbacks.add(callback)}
 interface ActivityLifecycleCallbacks {
  fun onActivityPreCreated(activity:Activity,savedInstanceState:Bundle?) {}
  fun onActivityCreated(activity:Activity,savedInstanceState:Bundle?)
  fun onActivityResumed(activity:Activity)
  fun onActivityPaused(activity:Activity)
  fun onActivityDestroyed(activity:Activity)
  fun onActivityStarted(activity:Activity)
  fun onActivityStopped(activity:Activity)
  fun onActivitySaveInstanceState(activity:Activity,outState:Bundle)
 }
}
class Window {val decorView=android.view.View()}
open class Activity:Context() {
 var requestedOrientation=11
  set(value){field=value;orientationWrites++}
 var orientationWrites=0
 var isFinishing=false;var isDestroyed=false;var isChangingConfigurations=false
 var intent:android.content.Intent?=kotlin.run { null };var taskId=1;var focus=true;var windowed=false;var metricReduced=false;var back=0
 val isInMultiWindowMode:Boolean get()=windowed
 var isInPictureInPictureMode=false
 val window=Window()
 fun hasWindowFocus()=focus
 fun onBackPressed(){back++}
 fun startActivityForResult(intent:android.content.Intent,code:Int){}
}
''',
    'Observer.kt': '''package android.database
open class ContentObserver(handler:android.os.Handler){open fun onChange(selfChange:Boolean){}}
''',
    'Settings.kt': '''package android.provider
object Settings {object System {
 const val ACCELEROMETER_ROTATION="accelerometer_rotation"
 var reads=0;var writes=0
 fun getInt(resolver:android.content.Resolver,key:String,default:Int):Int {reads++;return resolver.rotate}
 fun putInt(resolver:android.content.Resolver,key:String,value:Int):Boolean {writes++;resolver.rotate=value;return true}
 fun getUriFor(key:String):Any=key
}}
''',
    'Sensors.kt': '''package android.hardware
class Sensor(val type:Int) {companion object {const val TYPE_ACCELEROMETER=1}}
class SensorEvent(val sensor:Sensor,val values:FloatArray,val timestamp:Long)
interface SensorEventListener {fun onSensorChanged(event:SensorEvent);fun onAccuracyChanged(sensor:Sensor?,accuracy:Int)}
class SensorManager {
 companion object {const val SENSOR_DELAY_UI=2;const val SENSOR_DELAY_NORMAL=3;val instance=SensorManager()}
 var available=true;var succeeds=true;var blockFirst=false;var registered=0;var delay=-1;var batch=-1
 var delivery:android.os.Handler?=kotlin.run { null };var current:SensorEventListener?=kotlin.run { null }
 private var wrapper:android.view.OrientationEventListener?=kotlin.run { null }
 val old=ArrayList<SensorEventListener>()
 fun getDefaultSensor(type:Int):Sensor?=if(available)Sensor(type) else kotlin.run { null }
 fun registerListener(listener:SensorEventListener,sensor:Sensor,rate:Int,latency:Int,handler:android.os.Handler):Boolean {
  registered++;delay=rate;batch=latency;delivery=handler;current=listener
  val proxy=object:android.view.OrientationEventListener(android.content.Context(),rate) {
   override fun onOrientationChanged(orientation:Int){if(!blockFirst||registered>1)sampleAngle(orientation)}
  }
  wrapper=proxy;proxy.enable();return succeeds
 }
 fun unregisterListener(listener:SensorEventListener){old.add(listener);if(current===listener){current=kotlin.run { null };wrapper?.disable()}}
 fun sampleAngle(angle:Int){if(angle !in 0..359){sample(0f,0f,9.81f);return};val r=Math.toRadians(angle.toDouble());sample((-Math.sin(r)*9.81).toFloat(),(Math.cos(r)*9.81).toFloat(),0f)}
 fun sample(x:Float,y:Float,z:Float,age:Long=0){current?.onSensorChanged(SensorEvent(Sensor(1),floatArrayOf(x,y,z),(android.os.SystemClock.now-age)*1_000_000L))}
}
''',
    'View.kt': '''package android.view
class ViewTreeObserver {
 var isAlive=true
 fun interface OnWindowFocusChangeListener {fun onWindowFocusChanged(focused:Boolean)}
 val focusListeners=ArrayList<OnWindowFocusChangeListener>()
 fun addOnWindowFocusChangeListener(listener:OnWindowFocusChangeListener){focusListeners.add(listener)}
 fun removeOnWindowFocusChangeListener(listener:OnWindowFocusChangeListener){focusListeners.remove(listener)}
 fun focus(value:Boolean){focusListeners.toList().forEach{it.onWindowFocusChanged(value)}}
}
open class View {var parent:View?=kotlin.run { null };var current=true;var visibility=0;val viewTreeObserver=ViewTreeObserver();companion object {const val GONE=8}}
abstract class OrientationEventListener(context:android.content.Context,val rate:Int=3) {
 var active=false;var lastAngle=-999
 abstract fun onOrientationChanged(orientation:Int)
 fun canDetectOrientation()=true
 fun enable(){active=true}
 fun disable(){active=false}
 companion object {
  var latest:OrientationEventListener?=kotlin.run { null };var suppressWrapper=false
  fun emit(angle:Int){latest?.takeIf{it.active&&it.lastAngle!=angle&&(!suppressWrapper||android.hardware.SensorManager.instance.current!=kotlin.run { null })}?.let{it.lastAngle=angle;it.onOrientationChanged(angle)}}
 }
 init {latest=this}
}
''',
    'Recycler.kt': '''package androidx.recyclerview.widget
open class RecyclerView(var nativeAdapter:Any?):android.view.View() {
 fun getAdapter():Any?=nativeAdapter
}
''',
    'Data.kt': '''package com.dragon.read.component.shortvideo.data.saas.video
class SaasVideoData(@JvmField var vertical:Boolean=false)
''',
    'Land.kt': '''package com.dragon.read.component.shortvideo.impl.fullscreen
class ShortSeriesLandActivity:android.app.Activity()
''',
    'Hooks.kt': '''package xyz.kejiyu.hongguo.hooks
import android.app.Activity
import android.os.Handler
import android.view.View
import com.dragon.read.component.shortvideo.data.saas.video.SaasVideoData
internal object TargetNames {const val CN_PACKAGE="com.phoenix.read";const val OVERSEA_PACKAGE="com.phoenix.read.oversea.gp"}
internal object Hooks {
 val mainHandler=Handler();var gPkg=TargetNames.CN_PACKAGE;var gTargetVersionCode=75232L
 var gMasterOn=true;var gAutoFullscreenOn=true;var gLandscapeFlipOn=false;var gLandscapeFlipDirection=-1;var gUiActive=true;var gCurrentActivity:Activity?=kotlin.run { null }
 var appCtx:android.content.Context?=kotlin.run { null };val gNames=Names();var holder:Holder?=kotlin.run { null }
 fun isWindowedMode(activity:Activity)=activity.windowed||activity.metricReduced
 fun currentShortVideoHolder():Pair<Any,Boolean>?=holder?.let{it to false}
 fun shortVideoHolderRoot(holder:Any)=(holder as Holder).root
 fun isInsideCurrentActivityDecor(view:View)=view.current
 fun findFieldValue(owner:Any,name:String):Any?=owner.javaClass.getDeclaredField(name).get(owner)
 var gUiOwner:java.lang.ref.WeakReference<Activity>?=kotlin.run { null }
 var gUiFocusObserver:android.view.ViewTreeObserver?=kotlin.run { null }
 var gUiFocusListener:android.view.ViewTreeObserver.OnWindowFocusChangeListener?=kotlin.run { null }
 var gStartupGraceOwner:java.lang.ref.WeakReference<Activity>?=kotlin.run { null }
 var gStartupGraceUntil=0L
 var gBottomTabsOn=false
 fun bottomTabsHidden()=false
 fun findNativeMainBottomFrame(activity:Activity?):View?=kotlin.run { null }
 var gPlayerOn=false;var gVideoPaused=false
 val pauseRecovery=PauseState()
 fun initPrefs(context:android.content.Context){}
 fun stopPeriodicScan(){gUiActive=false}
 fun refreshVideoPauseState(reason:String){}
 fun requestUiRefresh(){}
 fun isCnPlayerLayout()=false
 fun isCnLegacy63599()=gPkg==TargetNames.CN_PACKAGE && gTargetVersionCode==63599L
 fun guardUiFirstDraw(view:View){}
 fun armStartupDrawGuard(view:View,windowMs:Long){}
 fun liveHolderPaused(holder:Any):Boolean?=false
 fun detectPausedFromVideoLayers():Boolean?=false
 fun commitVideoPaused(value:Boolean,reason:String){gVideoPaused=value}
__PRODUCTION_STARTUP_UI__
__PRODUCTION_START_UI_SESSION__
}
internal class PauseState {fun start(){};fun invalidate(){}}
internal object StatusScreenRules {fun changed(){}}
internal object AutoClose {fun bind(activity:Activity){}}
internal object StatusBarContrast {fun refresh(activity:Activity,invalidate:Boolean){}}
internal object PreplayOverlayRecovery {fun schedule(){}}
internal object StartupPlaybackBlock {fun schedule(){}}
internal class Names {val speedController="xyz.kejiyu.hongguo.hooks.Controller";val fullscreenEnterMethod="enter";val fullscreenDataField="data"}
internal object ProfileInspector {
 fun fields(type:Class<*>)=type.declaredFields.toList()
 fun allMethods(type:Class<*>)=type.declaredMethods.toList()
 fun load(name:String,loader:ClassLoader)=Class.forName(name,false,loader)
}
internal class Controller {
 var calls=0;var direction=-1;var source="";var onEnter:(()->Unit)?=kotlin.run { null }
 fun enter(data:SaasVideoData,source:String,direction:Int){calls++;this.source=source;this.direction=direction;onEnter?.invoke()}
}
internal class Holder(@JvmField var data:SaasVideoData,@JvmField val root:View,@JvmField var controller:Controller?)
''',
    'ReliabilityTest.kt': '''package xyz.kejiyu.hongguo.hooks
import android.app.Activity
import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.os.SystemClock
import android.view.OrientationEventListener
import android.view.View
import com.dragon.read.component.shortvideo.data.saas.video.SaasVideoData
import com.dragon.read.component.shortvideo.impl.fullscreen.ShortSeriesLandActivity
private var checks=0
private fun verify(value:Boolean,message:String){check(value){message};checks++}
fun main(args:Array<String>) {
 val scenario=args[0];val overseas=args[1]=="oversea";val rotation=args[2].toInt()
 Hooks.gPkg=if(overseas)TargetNames.OVERSEA_PACKAGE else TargetNames.CN_PACKAGE
 Hooks.gTargetVersionCode=if(overseas)74332 else 75232
 val activity=Activity();val app=Application();app.contentResolver.rotate=rotation
 if(scenario=="startup-focus") activity.focus=false
 val late=scenario in setOf("late-ui-focus","late-ui-ready","late-already-active","late-focus-feature-ready","ui-before-install",
  "late-ui-first-portrait","late-ui-idempotent","late-ui-master-off")
 if(late){Hooks.gUiActive=false;activity.focus=false}
 if(scenario=="late-focus-feature-ready") Hooks.gAutoFullscreenOn=false
 if(scenario=="cold-window-metrics") activity.metricReduced=true
 val manager=android.hardware.SensorManager.instance
 if(scenario in setOf("raw-focus-first","raw-focus-idempotent")){activity.focus=false;manager.blockFirst=true;OrientationEventListener.suppressWrapper=true}
 if(scenario in setOf("raw-watchdog","raw-watchdog-bounded","raw-watchdog-cancel"))manager.blockFirst=true
 if(scenario=="raw-no-sensor")manager.available=false
 if(scenario=="raw-register-failed")manager.succeeds=false
 val controller=Controller();val data=SaasVideoData();val root=View()
 val holder=Holder(data,root,controller);Hooks.holder=holder;Hooks.gCurrentActivity=activity
 val method=Controller::class.java.getDeclaredMethod("enter",SaasVideoData::class.java,String::class.java,Integer.TYPE)
 if(scenario=="ui-before-install") Hooks.scheduleStartupUiApply(activity)
 AutoFullscreen.install(app,method)
 fun advance(amount:Long){Hooks.mainHandler.advance(SystemClock.now+amount)}
 fun angle(value:Int){OrientationEventListener.emit(value)}
 val intent=Intent().apply{component=ComponentName(AutoFullscreenContract.LAND_ACTIVITY)}
 fun launch(){AutoFullscreen.markLaunch(activity,intent)}
 when(scenario) {
  "raw-focus-first","raw-focus-idempotent"->{
   verify(OrientationEventListener.latest?.active==true,"cold foreground listener is enabled before focus")
   angle(270);advance(400);verify(controller.calls==0,"pre-focus first subscription produces no valid sample")
   activity.focus=true;AutoFullscreen.resume(activity)
   controller.onEnter={launch()};angle(270);advance(179);verify(controller.calls==0,"fresh raw sample still observes debounce")
   if(scenario=="raw-focus-idempotent")repeat(12){AutoFullscreen.resume(activity)}
   advance(1);verify(controller.calls==1,"fresh sample launches at 180ms without any wrapper first callback")
   verify(manager.registered==2,"first-focus recovery re-subscribes exactly once despite repeated UI refresh")
  }
  "raw-watchdog","raw-watchdog-bounded","raw-watchdog-cancel"->{
   verify(manager.registered==1,"one raw subscription at focused startup")
   if(scenario=="raw-watchdog-cancel"){
    app.lifecycle.single().onActivityPaused(activity);advance(5000)
    verify(manager.registered==1,"background removes cold-start one-shot restart")
   }else{
    advance(349);verify(manager.registered==1,"cold restart not before 350ms")
    advance(1);verify(manager.registered==2,"no raw sample triggers one bounded restart")
    if(scenario=="raw-watchdog-bounded"){
     advance(6000);verify(manager.registered==2&&controller.calls==0,"no repeated registrations or guessed orientation without real sample")
    }else{
     controller.onEnter={launch()};angle(270);advance(180)
     verify(controller.calls==1,"recovered raw first sample enters before one second")
    }
   }
  }
  "raw-direct"->{
   controller.onEnter={launch()};manager.sample(-9.81f,0f,0f);advance(180)
   verify(controller.calls==1,"raw accelerometer enters without OrientationEventListener callback")
   verify(manager.batch==0&&manager.delay==android.hardware.SensorManager.SENSOR_DELAY_UI,"UI sampling has explicit zero batch latency")
   verify(manager.delivery===Hooks.mainHandler,"sensor and posture state share main handler")
  }
  "raw-focus-received"->{
   activity.focus=false;manager.sample(0f,9.81f,0f);advance(180)
   activity.focus=true;AutoFullscreen.resume(activity)
   verify(manager.registered==1,"first-focus restart is skipped if raw delivery already works")
  }
  "raw-stale"->{
   advance(1000);controller.onEnter={launch()};manager.sample(-9.81f,0f,0f,900);advance(180)
   verify(controller.calls==0,"stale historical sample cannot launch")
   manager.sample(-9.81f,0f,0f);advance(180);verify(controller.calls==1,"fresh same angle recovers after stale sample")
  }
  "raw-old-callback"->{
   val callback=manager.current!!;app.lifecycle.single().onActivityPaused(activity)
   controller.onEnter={launch()};callback.onSensorChanged(android.hardware.SensorEvent(android.hardware.Sensor(1),floatArrayOf(-9.81f,0f,0f),SystemClock.elapsedRealtimeNanos()))
   advance(400);verify(controller.calls==0,"unregistered callback cannot mutate paused posture")
   app.lifecycle.single().onActivityResumed(activity);manager.sample(-9.81f,0f,0f);advance(180)
   verify(controller.calls==1,"fresh session still works after late old callback")
  }
  "raw-no-sensor","raw-register-failed"->{
   verify(OrientationEventListener.latest?.active!=true,"unavailable or rejected sensor is not marked active")
   manager.available=true;manager.succeeds=true;AutoFullscreen.refresh();controller.onEnter={launch()}
   manager.sample(-9.81f,0f,0f);advance(180);verify(controller.calls==1,"later valid registration recovers")
  }
  "raw-flat"->{
   controller.onEnter={launch()};manager.sample(0f,0f,9.81f);advance(400)
   verify(controller.calls==0,"flat raw accelerometer never rotates")
   manager.sample(-9.81f,0f,0f);advance(180);verify(controller.calls==1,"lifting from flat recovers")
  }
  "late-ui-first-portrait"->{
   Hooks.scheduleStartupUiApply(activity)
   activity.focus=true;controller.onEnter={launch()}
   angle(0);advance(180);verify(controller.calls==0,"cold startup portrait never opens fullscreen")
   angle(270);advance(180);verify(controller.calls==1,"first horizontal after portrait needs no manual page creation")
   verify(app.lifecycle.size==1,"cold startup installs one lifecycle observer")
  }
  "late-ui-idempotent"->{
   Hooks.scheduleStartupUiApply(activity);activity.focus=true;controller.onEnter={launch()}
   val firstSensor=OrientationEventListener.latest
   angle(270);advance(100);repeat(5){Hooks.startPeriodicScan()}
   verify(OrientationEventListener.latest===firstSensor,"UI refresh must not rebuild active sensor")
   advance(80);verify(controller.calls==1,"duplicate startup signals cannot reset in-flight first-turn debounce")
  }
  "late-ui-master-off"->{
   Hooks.gMasterOn=false;Hooks.scheduleStartupUiApply(activity);activity.focus=true
   verify(OrientationEventListener.latest?.active!=true,"master off startup cannot activate sensor")
   Hooks.gMasterOn=true;activity.window.decorView.viewTreeObserver.focus(true)
   controller.onEnter={launch()};angle(270);advance(180)
   verify(controller.calls==1,"master re-enabled at valid focus recovers first UI session")
  }
  "late-ui-focus"->{
   verify(OrientationEventListener.latest?.active!=true,"late install occurs after resume while no focus or UI session exists")
   Hooks.scheduleStartupUiApply(activity)
   verify(OrientationEventListener.latest?.active==true,"real startup UI handoff binds first foreground before any manual full screen")
   activity.focus=true;controller.onEnter={launch()};angle(270);advance(180)
   verify(controller.calls==1,"first turn directly enters from late startup without another onResume")
  }
  "late-ui-ready"->{
   activity.focus=true;Hooks.scheduleStartupUiApply(activity)
   controller.onEnter={launch()};angle(270);advance(180)
   verify(controller.calls==1,"late production startup UI path with focused window starts sensor")
  }
  "late-already-active"->{
   Hooks.gUiActive=true;Hooks.gUiOwner=java.lang.ref.WeakReference(activity)
   Hooks.startPeriodicScan()
   verify(OrientationEventListener.latest?.active==true,"already-active UI guard must not skip fullscreen handoff")
   activity.focus=true;controller.onEnter={launch()};angle(270);advance(180)
   verify(controller.calls==1,"idempotent UI start still recovers missing fullscreen session")
  }
  "late-focus-feature-ready"->{
   Hooks.scheduleStartupUiApply(activity)
   verify(OrientationEventListener.latest?.active!=true,"disabled feature never starts sensor on UI handoff")
   Hooks.gAutoFullscreenOn=true;activity.focus=true
   activity.window.decorView.viewTreeObserver.focus(true)
   verify(OrientationEventListener.latest?.active==true,"real window focus callback rebinds missing sensor session")
   controller.onEnter={launch()};angle(270);advance(180)
   verify(controller.calls==1,"first eligible focus starts sensor without creating manual full screen activity")
  }
  "ui-before-install"->{
   verify(OrientationEventListener.latest?.active==true,"UI ready before hook install is replayed by install snapshot")
   activity.focus=true;controller.onEnter={launch()};angle(270);advance(180)
   verify(controller.calls==1,"both startup orders support first turn")
  }
  "cold-metrics-on-turn"->{
   controller.onEnter={launch()};angle(270);advance(100);activity.metricReduced=true;advance(80)
   verify(controller.calls==1,"transient metrics during first gesture cannot discard stable event")
   verify(OrientationEventListener.latest?.active==true,"metric animation never disables fullscreen sensor")
  }
  "cold-window-metrics"->{
   verify(OrientationEventListener.latest?.active==true,"cold fullscreen-size transition must not be mistaken for split window")
   controller.onEnter={launch()};angle(270);advance(180)
   verify(controller.calls==1,"first stable turn launches with transient reduced window metrics")
   app.componentCallbacks.forEach{it.onConfigurationChanged(android.content.res.Configuration())};advance(300)
   verify(OrientationEventListener.latest?.active==true,"configuration update does not stop real fullscreen listener")
   verify(!activity.isInMultiWindowMode&&!activity.isInPictureInPictureMode,"real platform mode remains fullscreen")
  }
  "cold-existing-adapter"->{
   holder.controller=kotlin.run { null }
   val recycler=androidx.recyclerview.widget.RecyclerView(controller);root.parent=recycler
   controller.onEnter={launch()};angle(270);advance(180)
   verify(controller.calls==1,"already-created current RecyclerView adapter found on first turn without native warm-up")
  }
  "cold-pip"->{
   activity.isInPictureInPictureMode=true;AutoFullscreen.refresh()
   verify(OrientationEventListener.latest?.active!=true,"real picture-in-picture still disables sensor")
   angle(270);advance(1000);verify(controller.calls==0,"pip cannot be mistaken for full window metric change")
   activity.isInPictureInPictureMode=false;AutoFullscreen.refresh();controller.onEnter={launch()}
   angle(270);advance(180);verify(controller.calls==1,"return from actual pip can trigger without priming")
  }
  "cold-wrong-adapter"->{
   val other=androidx.recyclerview.widget.RecyclerView(Any());root.parent=other
   holder.controller=kotlin.run { null };angle(270);advance(180)
   verify(controller.calls==0,"unrelated parent adapter never used")
   other.nativeAdapter=controller;controller.onEnter={launch()};advance(250)
   verify(controller.calls==1,"current parent adapter binds during bounded recovery")
  }
  "cold-native-rejected"->{
   angle(270);advance(80)
   verify(!AutoFullscreen.skipNativeRequest(controller,AutoFullscreenContract.SENSOR_SOURCE),"native first attempt starts")
   AutoFullscreen.nativeRequest(AutoFullscreenContract.SENSOR_SOURCE){Unit}
   controller.onEnter={launch()};advance(350)
   verify(controller.calls==1,"synchronous native rejection releases pending before first stable module attempt")
  }
  "startup-focus"->{
   verify(OrientationEventListener.latest!!.active,"already-resumed UI installs sensor even before window focus")
   angle(270);advance(180);verify(controller.calls==0,"focus remains a request safety gate")
   activity.focus=true;controller.onEnter={launch()};advance(250)
   verify(controller.calls==1,"startup focus recovery works without another resume")
  }
  "multiwindow"->{
   angle(270);advance(180);advance(1000);val calls=controller.calls
   activity.windowed=true;AutoFullscreen.refresh();advance(6000)
   verify(controller.calls==calls&&!OrientationEventListener.latest!!.active,"multiwindow cancels queued retry")
   activity.windowed=false;AutoFullscreen.refresh();controller.onEnter={launch()};angle(270);advance(180)
   verify(controller.calls==calls+1,"same horizontal orientation can retry after leaving multiwindow")
  }
  "focus"->{
   activity.focus=false;angle(270);advance(180)
   verify(controller.calls==0,"no native entry while focus missing")
   activity.focus=true;controller.onEnter={launch()};advance(250)
   verify(controller.calls==1,"same stable horizontal retries after transient focus rejection")
   advance(5000);verify(controller.calls==1,"confirmed launch suppresses retry")
  }
  "holder"->{
   Hooks.holder=kotlin.run { null };angle(270);advance(180)
   verify(controller.calls==0,"unloaded holder waits")
   Hooks.holder=holder;controller.onEnter={launch()};advance(250)
   verify(controller.calls==1,"holder readiness recovered without another angle event")
  }
  "controller"->{
   holder.controller=kotlin.run { null };angle(270);advance(180)
   verify(controller.calls==0,"missing controller waits")
   holder.controller=controller;controller.onEnter={launch()};advance(250)
   verify(controller.calls==1,"controller readiness recovered without another angle event")
  }
  "root"->{
   root.current=false;angle(270);advance(180)
   verify(controller.calls==0,"foreign root never rotated")
   root.current=true;controller.onEnter={launch()};advance(250)
   verify(controller.calls==1,"root attachment recovered without another angle event")
  }
  "no-launch"->{
   controller.onEnter={if(controller.calls>=2)launch()};angle(270);advance(180)
   verify(controller.calls==1,"first native request may silently reject")
   advance(699);verify(controller.calls==1,"no retry before no-launch acknowledgement deadline")
   advance(251);verify(controller.calls==2,"silent native rejection no longer permanently suppresses holder")
   advance(10000);verify(controller.calls==2,"confirmed second launch ends retries")
  }
  "launch-exception"->{
   controller.onEnter={launch();if(controller.calls==1)error("startActivity failed")}
   angle(270);advance(180);verify(controller.calls==1,"exception after intent token does not count as entered page")
   advance(250);verify(controller.calls==2,"failed startActivity clears attempted-video barrier")
  }
  "exception"->{
   controller.onEnter={if(controller.calls==1)error("temporary native state") else launch()}
   angle(270);advance(180);verify(controller.calls==1,"native exception caught")
   advance(250);verify(controller.calls==2,"native exception gets bounded retry")
  }
  "bounded"->{
   angle(270);advance(20000)
   verify(controller.calls in 2..4,"silent rejection bounded to maximum four native calls")
   val calls=controller.calls;advance(20000);angle(270);advance(2000)
   verify(controller.calls==calls,"no continuous same-posture polling after budget")
   angle(0);advance(180);angle(270);advance(180)
   verify(controller.calls==calls+1,"new portrait-to-horizontal gesture can retry same holder")
  }
  "turn-away"->{
   activity.focus=false;angle(270);advance(180);angle(0);activity.focus=true;advance(6000)
   verify(controller.calls==0,"turning upright cancels rejected landscape recovery")
  }
  "unknown"->{
   angle(270);advance(180);verify(controller.calls==1,"first no-launch request recorded")
   angle(-1);advance(6000);verify(controller.calls==1,"unknown/flat cancels recovery")
   controller.onEnter={launch()};angle(270);advance(180)
   verify(controller.calls==2,"returning from unknown re-arms same horizontal posture")
  }
  "background"->{
   angle(270);advance(180);verify(controller.calls==1,"first no-launch request recorded")
   val previousSensor=OrientationEventListener.latest!!
   app.lifecycle.single().onActivityPaused(activity);advance(6000)
   verify(controller.calls==1&&!previousSensor.active,"background cancels retry and sensor")
   controller.onEnter={launch()};app.lifecycle.single().onActivityResumed(activity)
   verify(OrientationEventListener.latest!==previousSensor,"new sensor resets Android unchanged-angle suppression after resume")
   angle(270);advance(180);verify(controller.calls==2,"same horizontal direction works again after activity resume")
  }
  "disabled"->{
   angle(270);advance(180);verify(controller.calls==1,"initial request")
   Hooks.gAutoFullscreenOn=false;AutoFullscreen.refresh();advance(6000)
   verify(controller.calls==1,"feature disabled cancels queued recovery")
   Hooks.gAutoFullscreenOn=true;AutoFullscreen.refresh();controller.onEnter={launch()}
   angle(270);advance(180);verify(controller.calls==2,"reenable resets orientation session")
  }
  "sensor-stream"->{
   controller.onEnter={if(controller.calls>=2)launch()};angle(270);advance(180)
   repeat(48){advance(20);angle(if(it%2==0)267 else 273)}
   verify(controller.calls==2,"same posture sensor callbacks do not erase pending recovery")
  }
  "vertical"->{
   data.vertical=true;angle(270);advance(6000)
   verify(controller.calls==0,"no periodic retry for unsupported portrait media")
  }
  "session"->{
   controller.onEnter={launch()};angle(270);advance(180)
   verify(controller.calls==1,"initial automatic page requested")
   val land=ShortSeriesLandActivity().apply{this.intent=intent}
   val lifecycle=app.lifecycle.single();lifecycle.onActivityPaused(activity)
   lifecycle.onActivityCreated(land,kotlin.run { null });lifecycle.onActivityResumed(land)
   angle(0);advance(180);verify(land.back==1,"owned fullscreen exits after portrait")
   lifecycle.onActivityPaused(land);lifecycle.onActivityDestroyed(land);lifecycle.onActivityResumed(activity)
   angle(270);advance(180);verify(controller.calls==2,"repeat rotation same holder recovered after owned exit")
  }
  "reuse"->{
   controller.onEnter={launch()};angle(270);advance(180);advance(4000)
   verify(controller.calls==1,"confirmed launch once")
   angle(90);advance(180);verify(controller.calls==1,"same data retained until portrait to avoid reopening")
   holder.data=SaasVideoData();angle(270);advance(180)
   verify(controller.calls==2,"holder reuse with different video not permanently suppressed")
  }
  "unbind"->{
   controller.onEnter={Hooks.holder=kotlin.run { null };launch()}
   angle(270);advance(180);verify(controller.calls==1,"native entry may unbind current holder before launch hook")
   Hooks.holder=holder;advance(4000);angle(90);advance(180)
   verify(controller.calls==1,"request-time video identity retained after native unbind")
  }
  "portrait-focus"->{
   controller.onEnter={launch()};angle(270);advance(180)
   val land=ShortSeriesLandActivity().apply{this.intent=intent;focus=false}
   val lifecycle=app.lifecycle.single();lifecycle.onActivityPaused(activity)
   lifecycle.onActivityCreated(land,kotlin.run { null });lifecycle.onActivityResumed(land)
   angle(0);advance(180);verify(land.back==0,"owned page exit waits for focus")
   land.focus=true;advance(250);verify(land.back==1,"portrait exit rechecked after focus without new sensor angle")
  }
  "reverse-native-throws"->{
   activity.requestedOrientation=3;angle(90);advance(70)
   verify(!AutoFullscreen.skipNativeRequest(controller,AutoFullscreenContract.SENSOR_SOURCE),"accept host launch")
   val result=runCatching {AutoFullscreen.nativeRequest(AutoFullscreenContract.SENSOR_SOURCE){launch();error("launch failure")}}
   verify(result.isFailure&&activity.requestedOrientation==3,"restore immediately on native launch failure")
  }
  "reverse-fail","reverse-expire","reverse-disabled","reverse-host","reverse-native-first"->{
   activity.requestedOrientation=3
   if(scenario=="reverse-native-first"){
    angle(90);advance(70)
    verify(!AutoFullscreen.skipNativeRequest(controller,AutoFullscreenContract.SENSOR_SOURCE),"allow early native entry")
    AutoFullscreen.nativeRequest(AutoFullscreenContract.SENSOR_SOURCE){launch()}
   }else{
    controller.onEnter={launch();if(scenario=="reverse-fail")error("start failed")}
    angle(90);advance(180)
   }
   if(scenario!="reverse-fail")verify(activity.requestedOrientation==8,"right turn handed over before native launch")
   when(scenario){
    "reverse-expire","reverse-native-first"->advance(4001)
    "reverse-disabled"->{Hooks.gAutoFullscreenOn=false;AutoFullscreen.refresh()}
    "reverse-host"->{activity.requestedOrientation=1;advance(4001)}
   }
   verify(activity.requestedOrientation==(if(scenario=="reverse-host")1 else 3),"failed or cancelled handoff restores only our request")
  }
  "native-first"->{
   angle(270);advance(80)
   verify(!AutoFullscreen.skipNativeRequest(controller,AutoFullscreenContract.SENSOR_SOURCE),"first native sensor request allowed")
   verify(AutoFullscreen.skipNativeRequest(controller,AutoFullscreenContract.SENSOR_SOURCE),"duplicate pending native request suppressed")
   controller.onEnter={launch()};advance(1100)
   verify(controller.calls==1,"native unlaunched attempt can hand off to module recovery")
  }
  "flip-manual"->{
   Hooks.gAutoFullscreenOn=false;Hooks.gLandscapeFlipOn=true;AutoFullscreen.refresh()
   verify(OrientationEventListener.latest?.active!=true,"flip alone never listens on the portrait source page")
   angle(270);advance(400);verify(controller.calls==0,"flip alone never auto enters landscape playback")
   val land=ShortSeriesLandActivity().apply{this.intent=Intent().apply{component=ComponentName(AutoFullscreenContract.LAND_ACTIVITY)}}
   val lifecycle=app.lifecycle.single();lifecycle.onActivityPaused(activity)
   lifecycle.onActivityCreated(land,kotlin.run { null });lifecycle.onActivityResumed(land)
   verify(OrientationEventListener.latest?.active==true,"manual landscape page starts its own gravity listener")
   angle(270);advance(180);verify(land.requestedOrientation==0,"manual landscape page follows the left landscape posture")
   angle(90);advance(180);verify(land.requestedOrientation==8,"manual landscape page flips to the right landscape posture")
   angle(0);advance(180);verify(land.requestedOrientation==8&&land.back==0,"portrait posture never exits the manual landscape page")
   angle(270);advance(180);verify(land.requestedOrientation==0,"landscape posture still works after an upright turn")
   Hooks.gLandscapeFlipOn=false;AutoFullscreen.refresh()
   verify(land.requestedOrientation==11,"disable restores the host landscape orientation")
   verify(OrientationEventListener.latest?.active!=true,"disable stops the flip gravity listener")
  }
  "flip-gravity-manual"->{
   Hooks.gLandscapeFlipOn=true;AutoFullscreen.refresh()
   val land=ShortSeriesLandActivity().apply{this.intent=Intent().apply{component=ComponentName(AutoFullscreenContract.LAND_ACTIVITY)}}
   val lifecycle=app.lifecycle.single();lifecycle.onActivityPaused(activity)
   lifecycle.onActivityCreated(land,kotlin.run { null });lifecycle.onActivityResumed(land)
   angle(270);advance(180);verify(land.requestedOrientation==0,"gravity and flip together still flip a manual landscape page")
   angle(0);advance(180);verify(land.back==0,"manual landscape page is never auto exited")
   angle(90);advance(180);verify(land.requestedOrientation==8,"reverse landscape posture still flips")
  }
  "flip-off-manual"->{
   val land=ShortSeriesLandActivity().apply{this.intent=Intent().apply{component=ComponentName(AutoFullscreenContract.LAND_ACTIVITY)}}
   val lifecycle=app.lifecycle.single();lifecycle.onActivityPaused(activity)
   lifecycle.onActivityCreated(land,kotlin.run { null });lifecycle.onActivityResumed(land)
   angle(270);advance(180);verify(land.requestedOrientation==11,"flip off leaves the manual landscape orientation untouched")
   verify(land.orientationWrites==0,"flip off never writes the manual landscape orientation")
  }
  "flip-fixed-left"->{
   Hooks.gAutoFullscreenOn=false;Hooks.gLandscapeFlipOn=true;Hooks.gLandscapeFlipDirection=0;AutoFullscreen.refresh()
   val land=ShortSeriesLandActivity().apply{this.intent=Intent().apply{component=ComponentName(AutoFullscreenContract.LAND_ACTIVITY)}}
   val lifecycle=app.lifecycle.single();lifecycle.onActivityPaused(activity)
   lifecycle.onActivityCreated(land,kotlin.run { null });lifecycle.onActivityResumed(land)
   verify(land.requestedOrientation==0,"fixed left flip applies as soon as the manual landscape page resumes")
   verify(OrientationEventListener.latest?.active!=true,"fixed flip direction needs no gravity sensor")
   angle(90);advance(400);verify(land.requestedOrientation==0,"fixed flip direction ignores gravity posture changes")
   Hooks.gLandscapeFlipDirection=8;AutoFullscreen.refresh()
   verify(land.requestedOrientation==8,"choosing right flip in the menu updates the manual landscape page")
   Hooks.gLandscapeFlipOn=false;AutoFullscreen.refresh()
   verify(land.requestedOrientation==11,"turning flip off restores the host landscape orientation")
  }
  "flip-fixed-gravity"->{
   Hooks.gLandscapeFlipOn=true;Hooks.gLandscapeFlipDirection=8;AutoFullscreen.refresh()
   val land=ShortSeriesLandActivity().apply{this.intent=Intent().apply{component=ComponentName(AutoFullscreenContract.LAND_ACTIVITY)}}
   val lifecycle=app.lifecycle.single();lifecycle.onActivityPaused(activity)
   lifecycle.onActivityCreated(land,kotlin.run { null });lifecycle.onActivityResumed(land)
   verify(land.requestedOrientation==8,"fixed right flip applies with gravity flip enabled too")
   angle(270);advance(180);verify(land.requestedOrientation==8,"gravity posture never overrides a fixed flip direction")
   verify(land.back==0,"fixed flip manual landscape page is never auto exited")
  }
  "flip-direct-right"->{
   Hooks.gAutoFullscreenOn=false;Hooks.gLandscapeFlipOn=true;Hooks.gLandscapeFlipDirection=8;AutoFullscreen.refresh()
   val manualIntent=Intent().apply{component=ComponentName(AutoFullscreenContract.LAND_ACTIVITY)}
   AutoFullscreen.markLaunch(activity,manualIntent)
   verify(activity.requestedOrientation==8,"right flip pre-rotates the source page before the native page starts")
   val land=ShortSeriesLandActivity().apply{this.intent=manualIntent}
   val lifecycle=app.lifecycle.single();lifecycle.onActivityPaused(activity)
   lifecycle.onActivityPreCreated(land,kotlin.run { null })
   verify(land.requestedOrientation==8,"right flip is requested before the native onCreate")
   verify(activity.requestedOrientation==11,"source page orientation is restored when the native page takes over")
   lifecycle.onActivityCreated(land,kotlin.run { null });lifecycle.onActivityResumed(land)
   verify(land.requestedOrientation==8,"manual right flip stays right after resume")
  }
 }
 verify(android.provider.Settings.System.reads==0&&android.provider.Settings.System.writes==0,"recovery never reads/writes global rotation preference")
 verify(app.contentResolver.rotate==rotation,"system rotation setting untouched")
 println("PASS $checks recovery checks: $scenario ("+args[1]+", rotation=$rotation)")
}
''',
    'Test.kt': '''package xyz.kejiyu.hongguo.hooks
import android.app.Activity
import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.hardware.SensorManager
import android.os.SystemClock
import android.view.OrientationEventListener
import android.view.View
import com.dragon.read.component.shortvideo.data.saas.video.SaasVideoData
import com.dragon.read.component.shortvideo.impl.fullscreen.ShortSeriesLandActivity
private var count=0
private fun verify(condition:Boolean,message:String){check(condition){message};count++}
private fun angle(value:Int)=OrientationEventListener.emit(value)
private fun advance(amount:Long)=Hooks.mainHandler.advance(SystemClock.now+amount)
private fun event(value:Int,elapsed:Long=0){advance(elapsed);angle(value)}
private fun policy() {
 for(value in 0..359) {
  val radians=Math.toRadians(value.toDouble())
  verify(AutoFullscreenContract.orientation((-Math.sin(radians)*9.81).toFloat(),(Math.cos(radians)*9.81).toFloat(),0f)==value,"raw angle mapping $value")
 }
 for(values in listOf(floatArrayOf(0f,0f,9.81f),floatArrayOf(0f,0f,0f),floatArrayOf(Float.NaN,1f,0f),floatArrayOf(1f,Float.POSITIVE_INFINITY,0f))) {
  verify(AutoFullscreenContract.orientation(values[0],values[1],values[2])==-1,"flat/freefall/nonfinite samples rejected")
 }
 for(value in 0..359) {
  val result=AutoFullscreenContract.posture(value)
  verify(result==when(value){in 0..35,in 325..359->RotationPosture.PORTRAIT;in 55..125->RotationPosture.REVERSE_LANDSCAPE;
   in 235..305->RotationPosture.LANDSCAPE;else->kotlin.run { null }},"all angle entry boundaries $value")
 }
 for(value in listOf(-1,-5,360,720)) verify(AutoFullscreenContract.posture(value)==kotlin.run { null },"invalid orientation $value")
 verify(AutoFullscreenContract.posture(54)==kotlin.run { null },"hysteresis not an initial trigger")
 verify(AutoFullscreenContract.posture(54,RotationPosture.REVERSE_LANDSCAPE)==RotationPosture.REVERSE_LANDSCAPE,"landscape jitter retained")
 verify(AutoFullscreenContract.posture(44,RotationPosture.PORTRAIT)==RotationPosture.PORTRAIT,"portrait jitter retained")
 verify(AutoFullscreenContract.posture(45,RotationPosture.PORTRAIT)==kotlin.run { null },"diagonal boundary cancels")
 verify(AutoFullscreenContract.posture(134,RotationPosture.REVERSE_LANDSCAPE)==RotationPosture.REVERSE_LANDSCAPE,"reverse boundary retained")
 verify(AutoFullscreenContract.posture(135,RotationPosture.REVERSE_LANDSCAPE)==kotlin.run { null },"reverse outside deadband cancels")
 verify(AutoFullscreenContract.posture(226,RotationPosture.LANDSCAPE)==RotationPosture.LANDSCAPE,"landscape retained lower boundary")
 verify(AutoFullscreenContract.posture(315,RotationPosture.LANDSCAPE)==kotlin.run { null },"landscape outside deadband cancels")
 val settler=RotationSettler()
 verify(settler.observe(55,0)==180L,"default settle reduced to 180ms")
 verify(settler.commit(179)==kotlin.run { null },"no action before debounce")
 verify(settler.observe(54,90)==90L,"angle jitter does not reset timer")
 verify(settler.commit(180)==RotationPosture.REVERSE_LANDSCAPE,"boundary jitter commits on deadline")
 verify(settler.observe(90,190)==kotlin.run { null }&&settler.commit(500)==kotlin.run { null },"same posture not dispatched twice")
 verify(settler.observe(0,510)==180L,"portrait return debounce starts")
 verify(settler.commit(689)==kotlin.run { null }&&settler.commit(690)==RotationPosture.PORTRAIT,"portrait returns in 180ms")
 settler.clear()
 settler.observe(270,1000)
 verify(settler.observe(-1,1080)==kotlin.run { null }&&settler.commit(2000)==kotlin.run { null },"flat unknown cancels")
 verify(settler.observe(270,2100)==180L,"unknown recovery restarts debounce")
 settler.cancel()
 verify(settler.commit(3000)==kotlin.run { null },"lifecycle cancel prevents stale event")
 settler.clear();settler.observe(90,4000)
 verify(settler.observe(270,4090)==180L,"opposite landscape restarts stability window")
 verify(settler.commit(4269)==kotlin.run { null }&&settler.commit(4270)==RotationPosture.LANDSCAPE,"opposite landscape full stable window")
 val old=RotationSettler(650)
 old.observe(270,5000)
 verify(old.commit(5180)==kotlin.run { null }&&old.commit(5650)==RotationPosture.LANDSCAPE,"custom debounce constructor preserved")
 repeat(120){index->
  val noisy=RotationSettler();val start=index*1000L
  noisy.observe(55,start)
  for(offset in 10L..170L step 10) noisy.observe(if(offset%20L==0L)54 else 57,start+offset)
  verify(noisy.commit(start+180)==RotationPosture.REVERSE_LANDSCAPE,"noisy edge stable deadline $index")
 }
 for(master in listOf(false,true)) for(feature in listOf(false,true)) for(supported in listOf(false,true))
  verify(AutoFullscreenContract.enabled(master,feature,supported)==(master&&feature&&supported),"all independent enable gates")
}
fun main(args:Array<String>) {
 policy()
 val overseas=args.firstOrNull()=="oversea"
 val initialRotation=args.getOrNull(1)?.toInt()?:1
 Hooks.gPkg=if(overseas)TargetNames.OVERSEA_PACKAGE else TargetNames.CN_PACKAGE
 Hooks.gTargetVersionCode=if(overseas)74332 else 75232
 val app=Application()
 app.contentResolver.rotate=initialRotation
 val activity=object:Activity(){override val packageName=Hooks.gPkg}
 Hooks.gCurrentActivity=activity
 val root=View();val controller=Controller();val data=SaasVideoData()
 val targetIntent=Intent().apply{component=ComponentName(AutoFullscreenContract.LAND_ACTIVITY)}
 controller.onEnter={AutoFullscreen.markLaunch(activity,targetIntent)}
 Hooks.holder=Holder(data,root,controller)
 val entry=Controller::class.java.getDeclaredMethod("enter",SaasVideoData::class.java,String::class.java,Integer.TYPE)
 verify(AutoFullscreenContract.isEnterMethod(entry),"native method signature unchanged")
 AutoFullscreen.install(app,entry)
 fun sensor()=OrientationEventListener.latest!!
 verify(sensor().rate==SensorManager.SENSOR_DELAY_UI,"UI sensor sampling explicitly selected")
 verify(sensor().active,"foreground listener enabled regardless of system rotation")
 verify(app.contentResolver.observers.isEmpty(),"no system rotation setting observer registered")
 verify(app.contentResolver.rotate==initialRotation,"installation never changes user rotation preference")
 verify(app.lifecycle.size==1,"one lifecycle observer installed")
 angle(235)
 advance(179);verify(controller.calls==0,"driver not dispatched before 180ms")
 event(233);advance(1)
 verify(controller.calls==1&&controller.direction==0,"driver enters at wider landscape angle in 180ms")
 verify(controller.source==AutoFullscreenContract.SENSOR_SOURCE,"same native entry source")
 verify(activity.orientationWrites==0,"left launch does not touch portrait source")
 event(270,50);advance(1000);verify(controller.calls==1,"stable holding does not spam requests")
 AutoFullscreen.nativeRequest(AutoFullscreenContract.SENSOR_SOURCE){AutoFullscreen.markLaunch(activity,targetIntent)}
 val land=ShortSeriesLandActivity().apply{intent=targetIntent}
 val callback=app.lifecycle.single()
 callback.onActivityPaused(activity);callback.onActivityCreated(land,kotlin.run { null });callback.onActivityResumed(land)
 verify(land.requestedOrientation==0,"owned page must apply the launch direction before new samples")
 angle(90);advance(179);verify(land.requestedOrientation==0,"opposite side must settle")
 advance(1);verify(land.requestedOrientation==8,"right turn must rotate the existing landscape page")
 angle(270);advance(180);verify(land.requestedOrientation==0&&land.back==0&&controller.calls==1,"switch sides in place")
 angle(-1);advance(180);angle(270);advance(180)
 verify(land.orientationWrites==3,"same side must not rewrite orientation")
 angle(325);advance(180)
 verify(land.back==1,"portrait exits owned automatic page at 180ms")
 angle(0);advance(300);verify(land.back==1,"owned page exit deduplicated")
 callback.onActivityPaused(land);callback.onActivityDestroyed(land)
 callback.onActivityResumed(activity)
 angle(0);advance(180)
 val manual=ShortSeriesLandActivity().apply{intent=Intent()}
 callback.onActivityPaused(activity);callback.onActivityCreated(manual,kotlin.run { null });callback.onActivityResumed(manual)
 angle(35);advance(180)
 verify(manual.back==0,"manual fullscreen never auto-exited")
 angle(90);advance(180);verify(manual.orientationWrites==0,"never rotate manual fullscreen")
 callback.onActivityPaused(manual);callback.onActivityResumed(activity)
 event(0);advance(180)
 var before=controller.calls
 event(90);advance(80);callback.onActivityPaused(activity);advance(300)
 verify(controller.calls==before&&!sensor().active,"background transition cancels pending stability timer")
 callback.onActivityResumed(activity)
 app.contentResolver.rotation(0)
 verify(sensor().active,"system rotation lock leaves independent sensor active")
 event(270);advance(80)
 app.contentResolver.rotation(1)
 app.contentResolver.rotation(0)
 advance(99);verify(controller.calls==before,"system setting changes never shortcut debounce")
 advance(1);verify(controller.calls==before+1,"locked system still enters automatically at 180ms")
 verify(app.contentResolver.rotate==0,"automatic entry never unlocks system rotation")
 before=controller.calls
 event(0);advance(180);advance(4000)
 event(270);advance(70);event(-1);advance(200)
 verify(controller.calls==before,"unknown angle cancels pending native launch")
 data.vertical=true
 event(270);advance(180);verify(controller.calls==before,"portrait-only media still refused")
 data.vertical=false;event(0);advance(180)
 activity.windowed=true;AutoFullscreen.refresh()
 event(270);advance(250);verify(controller.calls==before&&!sensor().active,"multiwindow disables sensor")
 activity.windowed=false;AutoFullscreen.refresh();event(0);advance(180)
 Hooks.gAutoFullscreenOn=false;AutoFullscreen.refresh()
 verify(!sensor().active,"feature off disables sensor")
 event(270);advance(250);verify(controller.calls==before,"feature off never requests")
 Hooks.gAutoFullscreenOn=true;Hooks.gMasterOn=false;AutoFullscreen.refresh()
 verify(!sensor().active,"master off disables sensor")
 Hooks.gMasterOn=true;AutoFullscreen.refresh()
 event(0);advance(180)
 root.current=false;event(90);advance(180)
 verify(controller.calls==before,"stale page root not rotated")
 root.current=true;event(0);advance(180)
 activity.focus=false;event(90);advance(180)
 verify(controller.calls==before,"no focus prevents entry")
 activity.focus=true;event(0);advance(180)
 event(90);advance(180)
 verify(controller.calls==before+1&&controller.direction==8,"reverse landscape enters after protections cleared")
 verify(activity.requestedOrientation==8,"right orientation must be requested before Android starts the new page")
 val reverse=ShortSeriesLandActivity().apply{intent=targetIntent}
 callback.onActivityPaused(activity)
 callback.onActivityPreCreated(reverse,kotlin.run { null })
 verify(reverse.requestedOrientation==8,"reverse direction must be set before the native onCreate")
 verify(activity.requestedOrientation==11,"source released after target takes over")
 callback.onActivityCreated(reverse,kotlin.run { null });callback.onActivityResumed(reverse)
 verify(reverse.requestedOrientation==8,"reverse launch survives source pause and sensor reset")
 reverse.windowed=true;AutoFullscreen.refresh();angle(270);advance(180)
 verify(reverse.orientationWrites==1,"multi-window must not apply sensor rotations")
 reverse.windowed=false;AutoFullscreen.refresh()
 Hooks.gAutoFullscreenOn=false;AutoFullscreen.refresh()
 verify(reverse.requestedOrientation==11,"disable returns automatic page to native orientation")
 callback.onActivityPaused(reverse);callback.onActivityDestroyed(reverse);callback.onActivityResumed(activity)
 Hooks.gAutoFullscreenOn=true;AutoFullscreen.refresh()
 AutoFullscreen.install(app,entry)
 verify(app.lifecycle.size==1,"install remains idempotent")
 verify(android.provider.Settings.System.reads==0,"no reads of global rotation setting on sensor or launch paths")
 verify(android.provider.Settings.System.writes==0,"no writes of global rotation setting")
 verify(app.contentResolver.observers.isEmpty(),"lifecycle never re-registers old rotation gate observer")
 verify(app.contentResolver.rotate==0,"user rotation remains locked after full regression")
 Hooks.gAutoFullscreenOn=false;AutoFullscreen.refresh()
 verify(!AutoFullscreen.skipNativeRequest(controller,AutoFullscreenContract.SENSOR_SOURCE),"feature disabled preserves host sensor request")
 Hooks.gAutoFullscreenOn=true;AutoFullscreen.refresh()
 event(0);advance(180)
 val atDisable=controller.calls
 event(270);advance(80);Hooks.gAutoFullscreenOn=false;AutoFullscreen.refresh();advance(180)
 verify(controller.calls==atDisable&&!sensor().active,"feature off cancels in-flight request under rotation lock")
 Hooks.gAutoFullscreenOn=true;AutoFullscreen.refresh()
 verify(sensor().active,"feature on resumes while system stays locked")
 Hooks.gTargetVersionCode=-1;AutoFullscreen.refresh()
 verify(!sensor().active,"unsupported version still stops independent sensor")
 Hooks.gTargetVersionCode=if(overseas)74332 else 75232;AutoFullscreen.refresh()
 AutoFullscreen.install(app,kotlin.run { null })
 AutoFullscreen.refresh()
 verify(!sensor().active,"missing native query target still disables feature")
 println("PASS $count automatic fullscreen timing, hysteresis, independent rotation and lifecycle checks ("+
  (if(overseas) "oversea" else "cn")+", initial system rotation="+initialRotation+")")
}
''',
}


def main():
    parser = argparse.ArgumentParser(description='自动全屏真实生产策略、传感器回调和生命周期模拟，不安装 APK')
    parser.add_argument('--gradle-cache', type=Path, required=True)
    parser.add_argument('--minified', action='store_true')
    parser.add_argument('--recovery-only', action='store_true')
    parser.add_argument('--baseline-source', type=Path)
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[1]
    spec = importlib.util.spec_from_file_location('rotation_hook_test_base', root / 'tools/run_home_channel_regression.py')
    base = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(base)
    files = dict(FILES)
    for name in ['Api.kt', 'Module.kt']:
        files[name] = base.FILES[name]
    files['Api.kt'] = files['Api.kt'].replace('val thisObject: Any?', 'val thisObject: Any')
    files['Module.kt'] = files['Module.kt'].replace('fun hook(method: Method)', 'fun hook(method: java.lang.reflect.Member)').replace(
        'class Builder(val method: Method)', 'class Builder(val method: java.lang.reflect.Member)').replace(
        'Registry.hooks[method] = hooker', 'if(method is Method) Registry.hooks[method] = hooker')
    cache = args.gradle_cache / 'caches/modules-2/files-2.1'

    def jar(group, artifact, version):
        matches = list((cache / group / artifact / version).rglob('*.jar'))
        assert len(matches) == 1, (group, artifact, version)
        return str(matches[0])

    stdlib = jar('org.jetbrains.kotlin', 'kotlin-stdlib', '2.1.0')
    compiler = ':'.join([
        jar('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', '2.1.0'), stdlib,
        jar('org.jetbrains.kotlin', 'kotlin-script-runtime', '2.1.0'),
        jar('org.jetbrains.kotlin', 'kotlin-daemon-embeddable', '2.1.0'),
        jar('org.jetbrains.intellij.deps', 'trove4j', '1.0.20200330'),
        jar('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.6.4'),
        jar('org.jetbrains', 'annotations', '13.0'),
    ])
    source = args.baseline_source or root / 'app/src/main/kotlin/xyz/kejiyu/hongguo/hooks'
    with tempfile.TemporaryDirectory(prefix='hongguo-auto-fullscreen-') as directory:
        work = Path(directory)
        hook_source = read_hooks(source)
        startup_method = base.method(hook_source, 'scheduleStartupUiApply')
        session_method = base.method(hook_source, 'startPeriodicScan')
        for name, content in files.items():
            content = content.replace('__PRODUCTION_STARTUP_UI__', startup_method)
            content = content.replace('__PRODUCTION_START_UI_SESSION__', session_method)
            (work / name).write_text(content)
        sources = list(work.glob('*.kt')) + [source / name for name in ['CnHost.kt', 'AutoFullscreenPolicy.kt', 'AutoFullscreen.kt', 'AutoFullscreenSensor.kt']]
        subprocess.run(['java', '-cp', compiler, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-nowarn', '-no-stdlib',
                        '-no-reflect', '-classpath', stdlib, '-d', str(work / 'classes')] + list(map(str, sources)), check=True)
        runtime = str(work / 'classes') + ':' + stdlib
        if args.minified:
            program, library = work / 'program.jar', work / 'fixture.jar'
            with zipfile.ZipFile(program, 'w') as app, zipfile.ZipFile(library, 'w') as fixture:
                for path in (work / 'classes').rglob('*.class'):
                    name = path.relative_to(work / 'classes').as_posix()
                    destination = app if name.startswith(('xyz/kejiyu/hongguo/hooks/AutoFullscreen',
                        'xyz/kejiyu/hongguo/hooks/RotationSettler', 'xyz/kejiyu/hongguo/hooks/RotationPosture')) else fixture
                    destination.write(path, name)
            rules = work / 'r8.pro'
            rules.write_text('-dontwarn **\n-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.AutoFullscreen** { *; }\n'
                             '-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.Rotation** { *; }\n')
            output = work / 'minified'
            output.mkdir()
            subprocess.run(['java', '-Xmx768m', '-cp', jar('com.android.tools.build', 'builder', '8.13.0'),
                            'com.android.tools.r8.R8', '--release', '--classfile', '--output', str(output),
                            '--lib', os.environ.get('JAVA_HOME', '/usr/lib/jvm/java-17-openjdk-arm64'),
                            '--lib', str(library), '--lib', stdlib, '--pg-conf', str(rules), str(program)], check=True)
            optimized = work / 'optimized.jar'
            with zipfile.ZipFile(optimized, 'w') as archive:
                for path in output.rglob('*.class'):
                    archive.write(path, path.relative_to(output).as_posix())
            runtime = str(optimized) + ':' + runtime
        if args.baseline_source:
            reproduced = 0
            for scenario in ['raw-focus-first', 'raw-direct']:
                result = subprocess.run(['java', '-cp', runtime, 'xyz.kejiyu.hongguo.hooks.ReliabilityTestKt',
                                         scenario, 'cn', '0'], capture_output=True, text=True)
                print('BASELINE', scenario, 'REPRODUCED_FAILURE' if result.returncode else 'UNEXPECTED_PASS', flush=True)
                if result.returncode:
                    reproduced += 1
                    print(result.stderr.splitlines()[0], flush=True)
            assert reproduced == 2
            return
        if not args.recovery_only:
            for edition in ['cn', 'oversea']:
                for rotation in ['0', '1']:
                    subprocess.run(['java', '-cp', runtime, 'xyz.kejiyu.hongguo.hooks.TestKt', edition, rotation], check=True)
        for edition in ['cn', 'oversea']:
            for rotation in ['0', '1']:
                for scenario in ['reverse-native-throws','reverse-fail','reverse-expire','reverse-disabled','reverse-host','reverse-native-first','raw-watchdog', 'raw-watchdog-bounded', 'raw-watchdog-cancel', 'raw-focus-first', 'raw-focus-idempotent', 'raw-direct', 'raw-focus-received', 'raw-stale', 'raw-old-callback', 'raw-no-sensor', 'raw-register-failed', 'raw-flat', 'late-ui-focus', 'late-ui-ready', 'late-already-active', 'late-focus-feature-ready', 'ui-before-install', 'late-ui-first-portrait', 'late-ui-idempotent', 'late-ui-master-off', 'cold-metrics-on-turn', 'cold-window-metrics', 'cold-existing-adapter', 'cold-native-rejected', 'cold-pip', 'cold-wrong-adapter', 'startup-focus', 'multiwindow', 'focus', 'holder', 'controller', 'root', 'no-launch', 'exception', 'bounded',
                                 'launch-exception', 'turn-away', 'unknown', 'background', 'disabled', 'sensor-stream', 'vertical',
                                 'session', 'reuse', 'unbind', 'portrait-focus', 'native-first',
                                 'flip-manual', 'flip-gravity-manual', 'flip-off-manual',
                                 'flip-fixed-left', 'flip-fixed-gravity', 'flip-direct-right']:
                    subprocess.run(['java', '-cp', runtime, 'xyz.kejiyu.hongguo.hooks.ReliabilityTestKt',
                                    scenario, edition, rotation], check=True)
    production = (source / 'AutoFullscreen.kt').read_text()
    sensor = (source / 'AutoFullscreenSensor.kt').read_text()
    assert 'OrientationEventListener' not in production + sensor
    assert 'SensorManager.SENSOR_DELAY_UI, 0, handler' in sensor
    assert 'active !== this' in sensor and 'elapsedRealtimeNanos()' in sensor
    assert all(token not in production + sensor for token in ['ACCELEROMETER_ROTATION', 'Settings.System', 'ContentObserver', 'stopObserving'])
    hooks = read_hooks(source)
    assert '独立于系统自动旋转：横放进入原生全屏' in hooks
    assert 'Hooks.isWindowedMode' not in production
    assert 'activity.isInMultiWindowMode' in production and 'activity.isInPictureInPictureMode' in production
    assert 'getMethod("getAdapter")' in production
    startup = base.method(hooks, 'scheduleStartupUiApply')
    ui_session = base.method(hooks, 'startPeriodicScan')
    assert startup.index('gCurrentActivity = activity') < startup.index('startPeriodicScan()')
    assert ui_session.index('AutoFullscreen.resume(activity)') < ui_session.index('if (gUiActive &&')
    assert 'owner.get()?.let { AutoFullscreen.resume(it) }' in ui_session
    print('PASS 11 production raw-sensor/zero-batch/freshness, native-window-mode and startup/focus wiring checks')


if __name__ == '__main__':
    main()
