import argparse
import importlib.util
from pathlib import Path
import subprocess
import tempfile


def main():
    parser = argparse.ArgumentParser(description='真实启动暂停及更新屏蔽 Hook 的 JVM 模拟，不安装宿主')
    parser.add_argument('--gradle-cache', type=Path, required=True)
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[1]
    spec = importlib.util.spec_from_file_location('home_channel_tests', root / 'tools/run_home_channel_regression.py')
    base = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(base)
    files = {name: base.FILES[name] for name in ['Api.kt', 'Module.kt']}
    files['Platform.kt'] = '''package android.os
object SystemClock {var now=1000L;fun uptimeMillis()=now}
class Looper {companion object {val main=Looper();val other=Looper();var active=main;fun myLooper()=active;fun getMainLooper()=main}}
class Handler(looper:Looper) {
 fun post(task:Runnable){tasks.add(SystemClock.now to task)}
 fun postDelayed(task:Runnable,delay:Long){tasks.add(SystemClock.now+delay to task)}
 fun removeCallbacks(task:Runnable){tasks.removeAll {it.second===task}}
 companion object {val tasks=ArrayList<Pair<Long,Runnable>>();fun drain(){var n=0;while(tasks.any {it.first<=SystemClock.now}) {check(++n<100);val ready=tasks.filter {it.first<=SystemClock.now};tasks.removeAll(ready.toSet());ready.forEach {it.second.run()}}}}
}
'''
    files['Rect.kt'] = '''package android.graphics
class Rect {var left=0;var top=0;var right=1000;var bottom=1000;fun contains(x:Int,y:Int)=x>=left&&x<right&&y>=top&&y<bottom}
'''
    files['View.kt'] = '''package android.view
open class View {
 var isShown=true;var alpha=1f;var isClickable=false;var parent:View?=kotlin.run { null }
 var left=0;var top=0;var right=1000;var bottom=1000;var render=false;var isAttachedToWindow=true;val viewTreeObserver=ViewTreeObserver()
 fun getGlobalVisibleRect(rect:android.graphics.Rect):Boolean {rect.left=left;rect.top=top;rect.right=right;rect.bottom=bottom;return isShown}
 fun hasOnClickListeners()=isClickable
 fun invalidate(){}
}
class ViewTreeObserver {
 var isAlive=true;val listeners=ArrayList<OnPreDrawListener>()
 fun interface OnPreDrawListener {fun onPreDraw():Boolean}
 fun addOnPreDrawListener(value:OnPreDrawListener){listeners.add(value)}
 fun removeOnPreDrawListener(value:OnPreDrawListener){listeners.remove(value)}
 fun draw(){listeners.toList().forEach {check(it.onPreDraw())}}
}
open class ViewGroup:View() {val children=ArrayList<View>();val childCount get()=children.size;fun getChildAt(index:Int)=children[index];fun add(view:View){children.add(view);view.parent=this}}
class MotionEvent(val actionMasked:Int,val downTime:Long,val eventTime:Long,val rawX:Float=500f,val rawY:Float=500f,val pointerCount:Int=1) {
 companion object {const val ACTION_DOWN=0;const val ACTION_UP=1;const val ACTION_MOVE=2;const val ACTION_CANCEL=3;const val ACTION_POINTER_DOWN=5}
}
class ViewConfiguration {val scaledTouchSlop=10;companion object {fun get(activity:android.app.Activity)=ViewConfiguration();fun getLongPressTimeout()=500;fun getDoubleTapTimeout()=300}}
'''
    files['Activity.kt'] = '''package android.app
import io.github.libxposed.api.Registry
class Window {val decorView=android.view.ViewGroup()}
open class Activity {val window=Window();var isFinishing=false;var isDestroyed=false;var isInPictureInPictureMode=false;var isInMultiWindowMode=false;var focused=true;fun hasWindowFocus()=focused;fun dispatchTouchEvent(event:android.view.MotionEvent):Boolean=Registry.call(this,"dispatchTouchEvent",arrayOf(android.view.MotionEvent::class.java),event,original={true}) as Boolean}
'''
    files['Hooks.kt'] = '''package xyz.kejiyu.hongguo.hooks
import android.app.Activity
import android.view.View
import java.lang.ref.WeakReference
internal object Hooks {
 var gMasterOn=false;var gAutoPlayOff=false;var gBlockAppUpdate=false;var gCommentDialogShowing=false;var gUiActive=true
 var gCurrentActivity:Activity?=kotlin.run { null };var current:Holder?=kotlin.run { null };var paused=true;var rightTouch=false
 val holderPlayers=HashMap<Any,WeakReference<Any>>()
 fun currentShortVideoHolder():Pair<Any,Int>?=current?.let {it to 2}
 fun currentCommentHolder():Any?=current
 fun commentVideoIdentity(holder:Any):CommentVideoIdentity?=(holder as? Holder)?.identity
 fun shortVideoHolderRoot(holder:Any)=(holder as Holder).root
 fun detectPausedFromShortVideoHolders():Boolean?=paused
 fun isRightControlTouch(event:android.view.MotionEvent)=rightTouch
 fun isVideoRenderNode(view:View)=view.render
}
internal class Holder(val root:android.view.ViewGroup) {var identity=CommentVideoIdentity("series","video","");@JvmField var controls:Controls?=kotlin.run { null }}
class Controls(val view:View) {fun getPlayButtonView()=view}
internal object PreplayOverlayOwnership {
 fun isRenderer(view:View)=view.render
 fun contains(root:View,view:View)=generateSequence(view) {it.parent}.any {it===root}
 fun majorityVisible(view:View)=view.isShown&&view.isAttachedToWindow&&view.alpha>0f
}
internal object PreplayOverlayRecovery {var repairs=0;fun schedule(){repairs++}}
internal object ProfileInspector {fun fields(type:Class<*>)=generateSequence(type) {it.superclass}.flatMap {it.declaredFields.asSequence()}.toList()}
'''
    files['SaasData.kt'] = '''package com.dragon.read.component.shortvideo.data.saas.video
class SaasVideoData(@JvmField var seriesId:String="series",@JvmField var vid:String="video",@JvmField var postId:String="")
'''
    files['Engine.kt'] = '''package com.ss.ttvideoengine
import io.github.libxposed.api.Registry
interface VideoEngineCallback
class TTVideoEngine {
 var plays=0;var pauses=0;var callback:VideoEngineCallback?=kotlin.run { null };var playing=false;var failPlay=false;var vid="v02-stream-video";var state=0;var asyncPause=false;var prepared=true;var position=0;var muted=false;var audibleStarts=0;var muteWrites=0;var asyncMute=false;val muteQueue=java.util.ArrayDeque<Boolean>()
 fun isMute():Boolean=Registry.call(this,"isMute",emptyArray(),original={muted}) as Boolean
 fun setIsMute(value:Boolean){Registry.call(this,"setIsMute",arrayOf(java.lang.Boolean.TYPE),value,original={muteWrites++;val requested=it[0] as Boolean;if(asyncMute)muteQueue.addLast(requested) else muted=requested;Unit})}
 fun drainMute(){while(muteQueue.isNotEmpty())muted=muteQueue.removeFirst()}
 fun isPrepared()=prepared
 fun getCurrentPlaybackTime()=position
 fun getVideoID()=vid
 fun getCurrentPlayPath()=""
 fun getPlaybackState()=state
 fun setVideoEngineCallback(value:VideoEngineCallback?) {Registry.call(this,"setVideoEngineCallback",arrayOf(VideoEngineCallback::class.java),value,original={callback=value;Unit})}
 fun play() {Registry.call(this,"play",emptyArray(),original={plays++;if(failPlay)error("native play");if(!muted)audibleStarts++;playing=true;state=1;Unit})}
 fun pause(){pauses++;if(!asyncPause){playing=false;state=2}}
}
'''
    files['Player.kt'] = '''package fixture
import com.ss.ttvideoengine.TTVideoEngine
import com.ss.ttvideoengine.VideoEngineCallback
import io.github.libxposed.api.Registry
open class ShortPlayer(var engine:TTVideoEngine):VideoEngineCallback {
 @JvmField var data=com.dragon.read.component.shortvideo.data.saas.video.SaasVideoData()
 var callbacks=0;var nativePauseCalls=0;var resumeCalls=0;var frameInitialized=false
 var render=android.view.View().apply {this.render=true}
 class Surface(private val view:android.view.View){fun getView()=view}
 fun getSurfaceHolder()=Surface(render)
 fun resume(){Registry.call(this,"resume",emptyArray(),original={resumeCalls++;engine.play();Unit})}
 fun pause(){nativePauseCalls++;engine.pause()}
 fun onVideoSecondFrame(engine:TTVideoEngine){Registry.call(this,"onVideoSecondFrame",arrayOf(TTVideoEngine::class.java),engine,original={callbacks++;Unit})}
 fun onFirstAVSyncFrame(engine:TTVideoEngine){Registry.call(this,"onFirstAVSyncFrame",arrayOf(TTVideoEngine::class.java),engine,original={callbacks++;Unit})}
 fun onCurrentPlaybackTimeUpdate(engine:TTVideoEngine,time:Int){engine.position=time;Registry.call(this,"onCurrentPlaybackTimeUpdate",arrayOf(TTVideoEngine::class.java,Integer.TYPE),engine,time,original={callbacks++;Unit})}
 fun onPrepare(engine:TTVideoEngine) {Registry.call(this,"onPrepare",arrayOf(TTVideoEngine::class.java),engine,original={callbacks++;Unit})}
 fun onPrepared(engine:TTVideoEngine) {Registry.call(this,"onPrepared",arrayOf(TTVideoEngine::class.java),engine,original={callbacks++;Unit})}
 fun onRenderStart(engine:TTVideoEngine) {Registry.call(this,"onRenderStart",arrayOf(TTVideoEngine::class.java),engine,original={callbacks++;frameInitialized=true;Unit})}
 fun onPlaybackStateChanged(engine:TTVideoEngine,state:Int) {Registry.call(this,"onPlaybackStateChanged",arrayOf(TTVideoEngine::class.java,Integer.TYPE),engine,state,original={callbacks++;Unit})}
}
class ForeignPlayer:VideoEngineCallback
class WidePlayer(engine:TTVideoEngine):ShortPlayer(engine) {
 @JvmField var H0:com.dragon.read.component.shortvideo.data.saas.video.SaasVideoData?=kotlin.run { null }
 @JvmField var y1:com.dragon.read.component.shortvideo.data.saas.video.SaasVideoData?=com.dragon.read.component.shortvideo.data.saas.video.SaasVideoData()
}
'''
    files['Dialog.kt'] = '''package com.dragon.read.widget.dialog
class DialogBase
'''
    files['Pop.kt'] = '''package com.dragon.read.pop
interface IProperties
'''
    files['Single.kt'] = '''package io.reactivex
class Single<T>(val value:T) {companion object {@JvmStatic fun just(value:Any):Single<Any> = Single(value)}}
'''
    files['UpdateApi.kt'] = '''package com.dragon.read.component.biz.api.update
interface ForceCallback
interface Popup {fun get():com.dragon.read.pop.IProperties;fun b():io.reactivex.Single<*>;fun a()}
interface NsUpdateService {
 fun checkUpdate();fun checkSmallUpdate();fun checkBigForceUpdate(callback:ForceCallback?):Boolean
 fun getGrayPopup():Popup;fun getOfficialPopup():Popup;fun exitUpdate()
}
class DefaultUpdateService:NsUpdateService {
 override fun checkUpdate(){};override fun checkSmallUpdate(){};override fun checkBigForceUpdate(callback:ForceCallback?)=false
 override fun getGrayPopup():Popup=error("not used");override fun getOfficialPopup():Popup=error("not used");override fun exitUpdate(){}
}
'''
    files['UpdateManager.kt'] = '''package com.dragon.read.component.biz.impl.update
import io.github.libxposed.api.Registry
import com.dragon.read.component.biz.api.update.Popup
import com.dragon.read.pop.IProperties
import com.dragon.read.widget.dialog.DialogBase
object Calls {var requests=0;var dialogs=0;var exits=0;var popup=0;var checks=0}
class UpdateManager {
 fun renamedDialog():DialogBase?=Registry.call(this,"renamedDialog",emptyArray(),original={Calls.dialogs++;DialogBase()}) as? DialogBase
 fun renamedDecision(value:IProperties):Boolean=Registry.call(this,"renamedDecision",arrayOf(IProperties::class.java),value,original={Calls.checks++;true}) as Boolean
 class RenamedPopup:Popup {
  override fun get():IProperties=object:IProperties{}
  override fun b():io.reactivex.Single<*> = Registry.call(this,"b",emptyArray(),original={Calls.requests++;io.reactivex.Single.just(true)}) as io.reactivex.Single<*>
  override fun a(){Registry.call(this,"a",emptyArray(),original={Calls.popup++;Calls.requests++;Unit})}
 }
}
'''
    files['UpdateService.kt'] = '''package com.dragon.read.component.biz.impl.update
import com.dragon.read.component.biz.api.update.*
import io.github.libxposed.api.Registry
class NsUpdateServiceImpl:NsUpdateService {
 override fun checkUpdate(){Registry.call(this,"checkUpdate",emptyArray(),original={Calls.requests++;Unit})}
 override fun checkSmallUpdate(){Registry.call(this,"checkSmallUpdate",emptyArray(),original={Calls.requests++;Unit})}
 override fun checkBigForceUpdate(callback:ForceCallback?):Boolean=Registry.call(this,"checkBigForceUpdate",arrayOf(ForceCallback::class.java),callback,original={Calls.requests++;true}) as Boolean
 override fun getGrayPopup():Popup=UpdateManager.RenamedPopup();override fun getOfficialPopup():Popup=UpdateManager.RenamedPopup()
 override fun exitUpdate(){Calls.exits++}
}
'''
    files['Test.kt'] = '''package xyz.kejiyu.hongguo.hooks
import io.github.libxposed.api.Registry
import xyz.kejiyu.hongguo.MainHook
import xyz.kejiyu.hongguo.LogUtil
import com.ss.ttvideoengine.TTVideoEngine
import fixture.ShortPlayer
import android.app.Activity
import android.os.SystemClock
import android.view.*
import com.dragon.read.component.biz.impl.update.*
fun main() {
 var checks=0
 fun verify(value:Boolean,message:String){check(value){message};checks++}
 val module=MainHook();val loader=module.javaClass.classLoader
 StartupPlaybackBlock.install(module,loader,ShortPlayer::class.java.name)
 verify(Registry.hooks.size==12,"twelve production ownership/frame/hold/audio installer hooks")
 val engine=TTVideoEngine();val player=ShortPlayer(engine);engine.setVideoEngineCallback(player)
 val activity=Activity();Hooks.gCurrentActivity=activity
 val root=ViewGroup().apply {render=true};val holder=Holder(root);root.add(player.render)
 Hooks.current=holder;Hooks.holderPlayers[holder]=java.lang.ref.WeakReference(player)
 fun draw(){android.os.Handler.drain();activity.window.decorView.viewTreeObserver.draw();android.os.Handler.drain()}
 fun tap(action:Int=MotionEvent.ACTION_UP,x:Float=500f,y:Float=500f,time:Long=android.os.SystemClock.now+50) {
  activity.dispatchTouchEvent(MotionEvent(action,android.os.SystemClock.now,time,x,y))
 }
 fun down(){tap(MotionEvent.ACTION_DOWN)}
 for(master in listOf(false,true)) for(enabled in listOf(false,true)) {
  Hooks.gMasterOn=master;Hooks.gAutoPlayOff=enabled;StartupPlaybackBlock.arm()
  val pauses=engine.pauses;val plays=engine.plays;engine.play();player.onPrepared(engine);draw()
  verify(engine.plays==plays+1&&engine.pauses==pauses,"never pause play or prepared before actual frame")
  player.onPlaybackStateChanged(engine,1);draw()
  verify(engine.pauses==pauses,"playing-state event before render is not a frame")
  player.onRenderStart(engine)
  verify(engine.pauses==pauses,"render callback returns before pause and UI work")
  draw()
  verify(engine.pauses-pauses==if(master&&enabled)1 else 0,"only current visible rendered page pauses")
 }
 for(master in listOf(false,true)) for(enabled in listOf(false,true)) {
  if(master&&enabled)continue
  Hooks.gMasterOn=master;Hooks.gAutoPlayOff=enabled;StartupPlaybackBlock.arm()
  for(nativeMuted in listOf(false,true)) {
   val cold=TTVideoEngine();cold.muted=nativeMuted;val coldPlayer=ShortPlayer(cold)
   val nativeWrites=cold.muteWrites
   cold.setVideoEngineCallback(coldPlayer);StartupPlaybackBlock.arm();StartupPlaybackBlock.schedule()
   cold.play();coldPlayer.resume();coldPlayer.onPrepare(cold);coldPlayer.onPrepared(cold);coldPlayer.onRenderStart(cold)
   coldPlayer.onCurrentPlaybackTimeUpdate(cold,120);coldPlayer.onPlaybackStateChanged(cold,1);draw()
   verify(cold.muted==nativeMuted,"disabled startup feature or master preserves original native mute state")
   verify(cold.muteWrites==nativeWrites,"disabled cold startup makes zero module mute writes across every callback")
   verify(cold.state==1&&cold.pauses==0,"disabled audio protection never pauses cold native video")
   cold.setIsMute(!nativeMuted);StartupPlaybackBlock.schedule();draw()
   verify(cold.muted==!nativeMuted&&cold.muteWrites==nativeWrites+1,"disabled native mute setter is forwarded exactly once")
  }
 }
 Hooks.gMasterOn=true;Hooks.gAutoPlayOff=true;StartupPlaybackBlock.arm()
 engine.play();player.onPrepared(engine);draw()
 verify(engine.playing,"black loading phase may prepare natively")
 player.onRenderStart(engine);draw()
 verify(!engine.playing&&player.frameInitialized,"first frame exists before first pause")
 player.onPrepared(engine);engine.play();player.resume();draw()
 verify(!engine.playing,"same-stream late prepared must not revoke an established startup hold")
 player.onPrepare(engine);engine.play();player.onPrepared(engine);draw()
 verify(engine.playing,"new prepare start invalidates old render and hold even for identical media")
 player.onRenderStart(engine);draw();verify(!engine.playing,"new preparation pauses only after a new frame")

 val callbacks=player.callbacks;player.onPlaybackStateChanged(engine,2);draw()
 verify(player.callbacks==callbacks+1,"pause callback preserved without recursive pause")
 StartupPlaybackBlock.arm();engine.play();Hooks.holderPlayers.clear();player.onPrepared(engine);draw()
 down();tap();verify(!StartupPlaybackBlock.holding(),"first click releases even without player binding or pause-state evidence")
 player.onRenderStart(engine);draw();verify(engine.playing,"late first frame after user click stays playing")
 Hooks.holderPlayers[holder]=java.lang.ref.WeakReference(player)
 StartupPlaybackBlock.arm();engine.play();player.onPrepared(engine);player.onRenderStart(engine);down();tap();draw()
 verify(engine.playing&&!StartupPlaybackBlock.holding(),"queued draw pause cancelled by first tap")
 StartupPlaybackBlock.arm();Hooks.paused=false;down();tap();verify(!StartupPlaybackBlock.holding(),"stale native playing status no longer traps click")
 Hooks.paused=true
 StartupPlaybackBlock.arm();Hooks.rightTouch=true;down();tap();verify(StartupPlaybackBlock.holding(),"right controls do not release");Hooks.rightTouch=false
 StartupPlaybackBlock.arm();down();tap(MotionEvent.ACTION_MOVE,750f);tap();verify(StartupPlaybackBlock.holding(),"swipe not a playback tap")
 StartupPlaybackBlock.arm();down();tap(x=750f);verify(StartupPlaybackBlock.holding(),"far up without move not tap")
 StartupPlaybackBlock.arm();down();tap(MotionEvent.ACTION_POINTER_DOWN);tap();verify(StartupPlaybackBlock.holding(),"multitouch not playback")
 StartupPlaybackBlock.arm();down();tap(MotionEvent.ACTION_CANCEL);tap();verify(StartupPlaybackBlock.holding(),"cancel not playback")
 StartupPlaybackBlock.arm();down();tap(time=android.os.SystemClock.now+900);verify(StartupPlaybackBlock.holding(),"long press not playback")
 StartupPlaybackBlock.arm();Hooks.gCommentDialogShowing=true;down();tap();verify(StartupPlaybackBlock.holding(),"comment dialog does not release");Hooks.gCommentDialogShowing=false
 StartupPlaybackBlock.arm();activity.focused=false;down();tap();verify(StartupPlaybackBlock.holding(),"unfocused window not playback");activity.focused=true
 StartupPlaybackBlock.arm();down();Hooks.current=Holder(root);tap();verify(StartupPlaybackBlock.holding(),"holder replaced during gesture");Hooks.current=holder
 StartupPlaybackBlock.arm();down();holder.identity=CommentVideoIdentity("series","rebound","");tap();verify(StartupPlaybackBlock.holding(),"same holder rebound during gesture")
 holder.identity=CommentVideoIdentity("series","video","")
 val button=View().apply {isClickable=true};root.add(button)
 StartupPlaybackBlock.arm();down();tap();verify(StartupPlaybackBlock.holding(),"ordinary control excluded")
 holder.controls=Controls(button);StartupPlaybackBlock.arm();down();tap();verify(!StartupPlaybackBlock.holding(),"native play button releases immediately")
 holder.controls=null;root.children.remove(button)
 val foreign=TTVideoEngine();foreign.setVideoEngineCallback(fixture.ForeignPlayer());foreign.play();draw()
 verify(foreign.playing&&foreign.pauses==0,"foreign video not touched")
 StartupPlaybackBlock.arm();engine.play();player.onPrepared(engine);player.onRenderStart(engine)
 player.render.isShown=false;draw();verify(engine.playing,"invisible renderer never paused")
 player.render.isShown=true;activity.window.decorView.viewTreeObserver.draw();verify(!engine.playing,"layout-late first eligible draw pauses")
 StartupPlaybackBlock.arm();engine.play();player.onPrepared(engine);player.onRenderStart(engine)
 player.render.isShown=false;draw();android.os.SystemClock.now+=1300;android.os.Handler.drain()
 player.render.isShown=true;activity.window.decorView.viewTreeObserver.draw();verify(engine.playing,"draw listener expires without polling")
 verify(activity.window.decorView.viewTreeObserver.listeners.isEmpty(),"timeout listener detached")
 StartupPlaybackBlock.arm();player.onRenderStart(engine);android.os.Handler.drain();StartupPlaybackBlock.onUiStopped()
 verify(activity.window.decorView.viewTreeObserver.listeners.isEmpty(),"UI stop detaches draw guard")
 val oldEngine=TTVideoEngine();oldEngine.setVideoEngineCallback(player);StartupPlaybackBlock.arm()
 val before=engine.pauses;player.onRenderStart(oldEngine);draw();verify(engine.pauses==before,"old engine frame rejected")
 engine.vid="new-video";engine.play();StartupPlaybackBlock.schedule();draw();verify(engine.playing,"same engine reused with other identity cannot use old frame")
 engine.vid="v02-stream-video";engine.setVideoEngineCallback(player)
 player.onRenderStart(engine);holder.identity=CommentVideoIdentity("series","other-page","");engine.play();draw()
 verify(engine.playing,"current holder video identity must match frame engine vid")
 holder.identity=CommentVideoIdentity("series","video","")
 engine.play();player.onPrepared(engine);StartupPlaybackBlock.schedule();draw();verify(engine.playing,"new prepare invalidates previous frame evidence")
 engine.failPlay=true
 verify(runCatching {engine.play()}.exceptionOrNull()?.message=="native play","native exception preserved");engine.failPlay=false
 engine.setVideoEngineCallback(null);player.onPrepared(engine);engine.setVideoEngineCallback(null);engine.play();draw();verify(engine.playing,"cleared ownership not paused")

 StartupPlaybackBlock.arm();engine.setVideoEngineCallback(player);engine.play();player.onRenderStart(engine);draw()
 verify(engine.state==2,"numeric content ID and v02 stream ID can pause without equality")
 var requests=engine.plays;var resumes=player.resumeCalls
 repeat(5){player.resume();engine.play()}
 verify(engine.state==2&&engine.plays==requests&&player.resumeCalls==resumes,"automatic resumes and engine play blocked after startup hold")
 android.os.SystemClock.now+=10000;android.os.Handler.drain();engine.play()
 verify(engine.state==2&&engine.plays==requests,"pause persists after listener timeout rather than flashing icon")
 down();tap();player.resume();draw()
 verify(engine.state==1&&engine.plays==requests+1&&player.resumeCalls==resumes+1,"first valid play tap releases held native methods")
 StartupPlaybackBlock.arm();Hooks.holderPlayers.clear();engine.play();player.onPrepared(engine);player.onRenderStart(engine);draw()
 verify(engine.state==2,"renderer ownership locates current player when holder callback binding was missed")
 Hooks.holderPlayers[holder]=java.lang.ref.WeakReference(fixture.ShortPlayer(TTVideoEngine()))
 engine.play();draw();verify(engine.state==2,"stale holder map cannot replace proven current renderer owner")
 Hooks.holderPlayers[holder]=java.lang.ref.WeakReference(player)
 StartupPlaybackBlock.arm();engine.play();player.onPrepared(engine);player.onRenderStart(engine);android.os.Handler.drain()
 val oldRender=player.render;player.render=View().apply {render=true};root.add(player.render);draw()
 verify(engine.state==1,"renderer replacement invalidates pending first-frame evidence")
 player.onRenderStart(engine);draw();verify(engine.state==2,"new renderer requires its own first frame")
 root.children.remove(player.render);player.render=oldRender
 StartupPlaybackBlock.arm();engine.play();player.onPrepared(engine);player.onVideoSecondFrame(engine);draw()
 verify(engine.state==2,"second frame can recover missed render-start callback")
 StartupPlaybackBlock.arm();engine.play();player.onPrepared(engine);player.onCurrentPlaybackTimeUpdate(engine,0);draw()
 verify(engine.state==1,"zero playback position is not frame evidence")
 engine.prepared=false;player.onCurrentPlaybackTimeUpdate(engine,120);draw()
 verify(engine.state==1,"progress cannot substitute for preparation while renderer is not ready")
 engine.prepared=true
 player.onCurrentPlaybackTimeUpdate(engine,120);draw();verify(engine.state==2,"progress event recovers callback installed after first frame")
 StartupPlaybackBlock.arm();engine.play();engine.position=180;player.onPlaybackStateChanged(engine,1);draw()
 verify(engine.state==2,"running shared engine with nonzero position recovers missed render callback")
 player.data.vid="other-content";engine.play();draw()
 verify(engine.state==1,"new content does not inherit old held engine")
 player.onRenderStart(engine);draw();verify(engine.state==1,"player content must match current page despite same stream")
 player.data.vid="video";engine.setVideoEngineCallback(player);StartupPlaybackBlock.arm();player.onFirstAVSyncFrame(engine);draw()
 verify(engine.state==2,"first AV sync frame eligible")
 engine.setVideoEngineCallback(player);requests=engine.plays;engine.play()
 verify(engine.plays==requests,"reassigning identical owner callback preserves active hold")
 StartupPlaybackBlock.onUiStopped();engine.play();verify(engine.state==1,"page stop releases held native owner")
 StartupPlaybackBlock.arm();player.onPrepared(engine);engine.asyncPause=true;player.onRenderStart(engine);draw()
 verify(engine.state==1,"asynchronous pause request is not a confirmed pause")
 requests=engine.plays;engine.play();verify(engine.plays==requests,"hold blocks restart while native pause is pending")
 val pendingPauses=engine.pauses;repeat(5){activity.window.decorView.viewTreeObserver.draw()}
 verify(engine.pauses==pendingPauses,"pending native pause is not resubmitted on every UI draw")
 engine.state=2;engine.playing=false;player.onPlaybackStateChanged(engine,2);draw()
 verify(LogUtil.records.any {it.contains("启动暂停已确认")},"native state 2 acknowledgement logged independently")
 down();tap();engine.asyncPause=false;engine.play();verify(engine.state==1,"manual click releases pending async hold")
 StartupPlaybackBlock.arm();player.onPrepared(engine);player.onRenderStart(engine);draw()
 engine.state=1;engine.playing=true;player.onPlaybackStateChanged(engine,1);draw()
 verify(engine.state==2&&!engine.playing,"already queued native playback is paused again after restart acknowledgement")
 StartupPlaybackBlock.arm();player.onPrepared(engine);player.onRenderStart(engine);draw();Hooks.gMasterOn=false
 engine.play();verify(engine.state==1,"master off releases hold without requiring user tap")
 Hooks.gMasterOn=true;Hooks.gAutoPlayOff=true;StartupPlaybackBlock.arm();player.onRenderStart(engine);draw();Hooks.gAutoPlayOff=false
 engine.play();verify(engine.state==1,"feature off releases hold immediately")
 Hooks.gAutoPlayOff=true;StartupPlaybackBlock.arm()
 verify(player.callbacks>0&&PreplayOverlayRecovery.repairs>0,"native frame and handoff callbacks used")
 StartupPlaybackBlock.arm();engine.setVideoEngineCallback(player);engine.setIsMute(false)
 val audible=engine.audibleStarts;engine.play();player.onPrepared(engine)
 verify(engine.isMute()&&engine.audibleStarts==audible,"first native play and prepare are silent before render callback")
 verify(engine.state==1,"audio gate allows preparation and first frame rather than pausing early")
 val muteWrites=engine.muteWrites;repeat(5){StartupPlaybackBlock.schedule();player.onCurrentPlaybackTimeUpdate(engine,120)}
 verify(engine.muteWrites==muteWrites,"frame and progress scheduling do not flood native mute message queue")
 player.onRenderStart(engine);draw();verify(engine.state==2&&engine.isMute(),"first-frame native pause keeps startup audio gate")
 engine.setIsMute(false);verify(engine.isMute(),"native unmute while held cannot leak startup audio")
 engine.asyncPause=true;StartupPlaybackBlock.arm();engine.play();player.onPrepared(engine);player.onRenderStart(engine);draw()
 verify(engine.state==1&&engine.isMute(),"asynchronous pause waiting window stays silent")
 down();tap();verify(!engine.isMute(),"valid first play tap restores last requested native mute before resume")
 engine.asyncPause=false;player.resume();verify(!engine.isMute()&&engine.state==1,"manual resume is audible after silent startup")
 engine.setIsMute(true);StartupPlaybackBlock.arm();engine.play();down();tap()
 verify(engine.isMute(),"engine originally muted remains muted after user release")
 engine.setIsMute(false);StartupPlaybackBlock.arm();engine.setIsMute(true);down();tap()
 verify(engine.isMute(),"native mute request during startup survives release")
 engine.setIsMute(false);StartupPlaybackBlock.arm();engine.setIsMute(true);engine.setIsMute(false);down();tap()
 verify(!engine.isMute(),"last native mute request wins without hardcoding unmute")
 engine.setIsMute(false);StartupPlaybackBlock.arm();engine.play();Hooks.gMasterOn=false;StartupPlaybackBlock.refreshAudio()
 verify(!engine.isMute(),"master off restores module-owned temporary mute immediately")
 Hooks.gMasterOn=true;StartupPlaybackBlock.arm();engine.play();Hooks.gAutoPlayOff=false;StartupPlaybackBlock.arm()
 verify(!engine.isMute(),"startup feature off restores temporary mute immediately")
 Hooks.gAutoPlayOff=true;StartupPlaybackBlock.arm();engine.play();StartupPlaybackBlock.onUiStopped()
 verify(!engine.isMute(),"UI stop does not leave engine permanently muted")
 engine.play();verify(engine.isMute(),"foreground playback is gated again while startup still held")
 engine.setVideoEngineCallback(fixture.ForeignPlayer());verify(!engine.isMute(),"callback ownership transfer restores native mute")
 foreign.setIsMute(false);foreign.play();verify(!foreign.isMute(),"unrelated engine is not muted")
 engine.setVideoEngineCallback(player);engine.setIsMute(false);StartupPlaybackBlock.arm();engine.failPlay=true
 verify(runCatching {engine.play()}.exceptionOrNull()?.message=="native play","audio gating preserves native play exception")
 engine.failPlay=false;Hooks.gAutoPlayOff=false;StartupPlaybackBlock.refreshAudio();verify(!engine.isMute(),"mute restored after native play exception and disable")
 Hooks.gAutoPlayOff=true;StartupPlaybackBlock.arm();down();tap();engine.play();player.onPrepared(engine)
 verify(!engine.isMute(),"late prepare after early user tap cannot remute manually released playback")
 Hooks.gMasterOn=true;Hooks.gAutoPlayOff=true;engine.setIsMute(false);engine.asyncMute=true
 StartupPlaybackBlock.arm();engine.play();engine.drainMute();verify(engine.muted,"asynchronous startup mute applies natively")
 StartupPlaybackBlock.arm();engine.drainMute();verify(engine.muted,"rearming still mutes before first frame")
 Hooks.gAutoPlayOff=false;StartupPlaybackBlock.arm();engine.drainMute()
 verify(!engine.muted,"async mute restoration must not be sampled as native preference during rearm")
 engine.asyncMute=false
 for(nativeMuted in listOf(false,true)) for(release in listOf("feature","master","tap","stop","transfer")) {
  Hooks.gMasterOn=false;Hooks.gAutoPlayOff=false;StartupPlaybackBlock.refreshAudio()
  val target=TTVideoEngine();target.muted=nativeMuted;target.asyncMute=true
  val owner=ShortPlayer(target);target.setVideoEngineCallback(owner)
  Hooks.gMasterOn=true;Hooks.gAutoPlayOff=true;StartupPlaybackBlock.arm();target.play();target.drainMute()
  repeat(3){StartupPlaybackBlock.arm()};target.drainMute()
  when(release) {
   "feature"->{Hooks.gAutoPlayOff=false;StartupPlaybackBlock.arm()}
   "master"->{Hooks.gMasterOn=false;StartupPlaybackBlock.refreshAudio()}
   "tap"->{down();tap()}
   "stop"->StartupPlaybackBlock.onUiStopped()
   "transfer"->target.setVideoEngineCallback(fixture.ForeignPlayer())
  }
  target.drainMute()
  verify(target.muted==nativeMuted,"async repeated rearm restores original state for $release")
  val writes=target.muteWrites;Hooks.gMasterOn=false;Hooks.gAutoPlayOff=false
  target.play();owner.onPrepared(target);StartupPlaybackBlock.schedule();draw();target.drainMute()
  verify(target.muted==nativeMuted&&target.muteWrites==writes,"late events after $release do not remute disabled playback")
 }
 Hooks.gMasterOn=false;Hooks.gAutoPlayOff=false;StartupPlaybackBlock.refreshAudio()
 val async=TTVideoEngine();val asyncOwner=ShortPlayer(async);async.setVideoEngineCallback(asyncOwner);async.asyncMute=true
 Hooks.gMasterOn=true;Hooks.gAutoPlayOff=true;StartupPlaybackBlock.arm();async.play();async.drainMute()
 StartupPlaybackBlock.arm();async.setIsMute(true);async.setIsMute(false);Hooks.gAutoPlayOff=false;StartupPlaybackBlock.arm();async.drainMute()
 verify(!async.muted,"latest explicit native unmute wins despite pending restore and mute messages")
 async.setIsMute(true);async.drainMute();Hooks.gAutoPlayOff=true;StartupPlaybackBlock.arm();Hooks.gAutoPlayOff=false;StartupPlaybackBlock.arm();async.drainMute()
 verify(async.muted,"explicit native mute requested while disabled survives next enabled session")
 Hooks.gAutoPlayOff=true;StartupPlaybackBlock.arm();val old=asyncOwner.engine;asyncOwner.engine=TTVideoEngine()
 val staleWrites=old.muteWrites;StartupPlaybackBlock.refreshAudio();old.drainMute()
 verify(old.muted,"lost engine ownership restores native originally muted state")
 val settledWrites=old.muteWrites;old.setIsMute(false);old.drainMute();StartupPlaybackBlock.schedule();old.drainMute()
 verify(!old.muted&&old.muteWrites==settledWrites+1,"stale player registry cannot intercept engine owned by another player")
 Hooks.gMasterOn=false;Hooks.gAutoPlayOff=false;StartupPlaybackBlock.refreshAudio()
 Hooks.gMasterOn=true;Hooks.gAutoPlayOff=true
 val wideEngine=TTVideoEngine();val widePlayer=fixture.WidePlayer(wideEngine)
 StartupPlaybackBlock.install(module,loader,fixture.WidePlayer::class.java.name)
 wideEngine.setVideoEngineCallback(widePlayer);root.add(widePlayer.render)
 StartupPlaybackBlock.arm();wideEngine.play();widePlayer.onPrepared(wideEngine);widePlayer.onRenderStart(wideEngine);draw()
 verify(wideEngine.state==2&&widePlayer.nativePauseCalls==1,"several bound data fields sharing one identity still pause after first frame")
 StartupPlaybackBlock.arm();widePlayer.y1=com.dragon.read.component.shortvideo.data.saas.video.SaasVideoData("series","other","")
 val widePauses=widePlayer.nativePauseCalls
 wideEngine.play();widePlayer.onPrepared(wideEngine);widePlayer.onRenderStart(wideEngine);draw()
 verify(wideEngine.state==1&&widePlayer.nativePauseCalls==widePauses,"conflicting data field identities are not guessed")
 root.children.remove(widePlayer.render)
 val hidden=object:ClassLoader(loader){override fun loadClass(name:String,resolve:Boolean):Class<*> {if(name=="com.dragon.read.component.biz.impl.update.UpdateManager")throw ClassNotFoundException(name);return super.loadClass(name,resolve)}}
 val initial=Registry.hooks.size;AppUpdateBlock.install(module,hidden)
 verify(Registry.hooks.size==initial,"overseas empty default service not falsely hooked")
 verify(LogUtil.records.any {it.contains("默认更新服务为空实现")},"overseas diagnostic states no native update manager")
 AppUpdateBlock.install(module,loader)
 verify(Registry.hooks.size==initial+7,"seven actual update hooks")
 val service=NsUpdateServiceImpl();val manager=UpdateManager();val popup=UpdateManager.RenamedPopup();val properties=popup.get()
 for(master in listOf(false,true)) for(enabled in listOf(false,true)) {
  Hooks.gMasterOn=master;Hooks.gBlockAppUpdate=enabled
  val blocked=master&&enabled;val requests=Calls.requests;val dialogs=Calls.dialogs;val popups=Calls.popup
  service.checkUpdate();service.checkSmallUpdate()
  verify(service.checkBigForceUpdate(null)==!blocked,"force returns not-scheduled false when blocked")
  verify(popup.b().value==!blocked,"async popup emits actual false value instead of hanging")
  popup.a();verify((manager.renamedDialog() != kotlin.run { null }) == !blocked,"dialog method discovered without obfuscated name")
  verify(manager.renamedDecision(properties)==!blocked,"decision discovered structurally")
  verify(Calls.requests-requests==if(blocked)0 else 5,"all native update request paths gated")
  verify(Calls.dialogs-dialogs==if(blocked)0 else 1,"native dialog not constructed when blocked")
  verify(Calls.popup-popups==if(blocked)0 else 1,"popup show blocked")
  val exits=Calls.exits;service.exitUpdate();verify(Calls.exits==exits+1,"exit and other service operations untouched")
 }
 verify(LogUtil.records.any {it.contains("共 7 个入口")},"success log requires actual seven installs")
 println("PASS $checks actual startup-pause and update-block installer checks")
}
'''
    cache = args.gradle_cache / 'caches/modules-2/files-2.1'
    def jar(group, artifact, version):
        matches = list((cache / group / artifact / version).rglob('*.jar'))
        if len(matches) != 1:
            parser.error(f'编译依赖缺失或不唯一: {group}:{artifact}:{version}')
        return str(matches[0])
    stdlib = jar('org.jetbrains.kotlin', 'kotlin-stdlib', '2.1.0')
    compiler = ':'.join([jar('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', '2.1.0'), stdlib,
        jar('org.jetbrains.kotlin', 'kotlin-script-runtime', '2.1.0'), jar('org.jetbrains.kotlin', 'kotlin-daemon-embeddable', '2.1.0'),
        jar('org.jetbrains.intellij.deps', 'trove4j', '1.0.20200330'), jar('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.6.4'),
        jar('org.jetbrains', 'annotations', '13.0')])
    source = root / 'app/src/main/kotlin/xyz/kejiyu/hongguo/hooks'
    with tempfile.TemporaryDirectory(prefix='hongguo-startup-update-') as temp:
        work = Path(temp)
        for name, content in files.items():
            (work / name).write_text(content, encoding='utf-8')
        sources = list(work.glob('*.kt')) + [source / 'StartupPlaybackBlock.kt', source / 'AppUpdateBlock.kt', source / 'CommentTargetPolicy.kt', source / 'PlaybackReflectionCache.kt']
        subprocess.run(['java', '-cp', compiler, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-nowarn', '-no-stdlib', '-no-reflect',
            '-classpath', stdlib, '-d', str(work / 'classes')] + list(map(str, sources)), check=True)
        subprocess.run(['java', '-cp', str(work / 'classes') + ':' + stdlib, 'xyz.kejiyu.hongguo.hooks.TestKt'], check=True)


if __name__ == '__main__':
    main()
