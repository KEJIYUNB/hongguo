from hook_sources import read_hooks
import argparse
import importlib.util
import os
from pathlib import Path
import subprocess
import tempfile
import zipfile


FILES = {
    'View.kt': r'''package android.view
open class View {
 var parent:View?=null
 var isAttachedToWindow=true
 val tasks=ArrayList<Runnable>()
 var applied=0
 var window=1
 var afterApply:(()->Unit)?=null
 fun postOnAnimation(task:Runnable){tasks.add(task)}
 fun draw(){val next=tasks.toList();tasks.clear();next.forEach {it.run()}}
}
''',
    'Looper.kt': r'''package android.os
class Looper {
 companion object {
  private val mainThread=Thread.currentThread()
  private val main=Looper()
  @JvmStatic fun myLooper():Looper?=if(Thread.currentThread()===mainThread)main else null
  @JvmStatic fun getMainLooper()=main
 }
}
object SystemClock {
 @JvmStatic fun uptimeMillis()=1000L
 @JvmStatic fun elapsedRealtimeNanos()=System.nanoTime()
}
class Handler {
 private val tasks=java.util.concurrent.ConcurrentLinkedQueue<Runnable>()
 val delayed=LinkedHashMap<Runnable,Long>()
 fun postDelayed(task:Runnable,delay:Long){delayed[task]=delay}
 fun removeCallbacks(task:Runnable){tasks.remove(task);delayed.remove(task)}
 fun queued()=tasks.size
 fun post(task:Runnable){tasks.add(task)}
 fun flush(){while(true){val task=tasks.poll()?:return;task.run()}}
}
''',
    'Activity.kt': r'''package android.app
class Window {val decorView=android.view.View()}
class Activity {
 var isFinishing=false
 var isDestroyed=false
 val window=Window()
}
''',
    'Log.kt': r'''package xyz.kejiyu.hongguo
object LogUtil {
 val counters=java.util.concurrent.ConcurrentHashMap<String,java.util.concurrent.atomic.AtomicInteger>()
 fun incr(name:String){counters.computeIfAbsent(name){java.util.concurrent.atomic.AtomicInteger()}.incrementAndGet()}
}
''',
    'Test.kt': r'''package xyz.kejiyu.hongguo.hooks
import android.view.View
import android.app.Activity
import android.os.Looper
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
private class SingleViewPager2Container:View()
private var count=0
private fun verify(value:Boolean,title:String){check(value){title};count++;println("PASS $title")}
private class Node(val id:Int,val parent:Node?=null) {
 override fun equals(other:Any?)=other is Node
 override fun hashCode()=0
}
private fun descendant(value:Node,root:Node):Boolean {
 var current=value.parent
 while(current!=null){if(current===root)return true;current=current.parent}
 return false
}
private fun refs(queue:UiRefreshQueue<Node>):List<WeakReference<Node>> {
 val field=UiRefreshQueue::class.java.getDeclaredField("pending").apply{isAccessible=true}
 @Suppress("UNCHECKED_CAST")
 return (field.get(queue) as List<WeakReference<Node>>).toList()
}
private class RacingMap(val copying:CountDownLatch,val changed:CountDownLatch):WeakHashMap<Any,Boolean>() {
 override val keys:MutableSet<Any> get() {
  val source=super.keys
  return object:AbstractMutableSet<Any>() {
   override val size:Int get()=source.size
   override fun add(element:Any)=error("read only fixture")
   override fun iterator():MutableIterator<Any> {
    val iterator=source.iterator()
    return object:MutableIterator<Any> {
     var first=true
     override fun hasNext()=iterator.hasNext()
     override fun next():Any {
      if(first){first=false;copying.countDown();check(changed.await(10,TimeUnit.SECONDS))}
      return iterator.next()
     }
     override fun remove()=iterator.remove()
    }
   }
  }
 }
}
fun main() {
 Looper.getMainLooper()
 val copying=CountDownLatch(1);val changed=CountDownLatch(1)
 val old=RacingMap(copying,changed);val keys=List(4){Any()};keys.forEach{old[it]=true}
 val mutation=Thread {check(copying.await(10,TimeUnit.SECONDS));old.clear();changed.countDown()}
 mutation.start()
 val reproduced=runCatching{old.keys.toList()}.exceptionOrNull()
 mutation.join(10000)
 verify(reproduced is ConcurrentModificationException,"old keySet.toList path deterministically reproduces reported exception")
 val queue=UiRefreshQueue<Node>(24,::descendant)
 verify(!queue.isNotEmpty() && queue.drain().isEmpty(),"empty queue drains safely")
 val a=Node(1);val b=Node(2);val child=Node(3,a);val grandchild=Node(4,child)
 verify(queue.offer(a) && queue.offer(a),"duplicate identity accepted without duplicate entry")
 verify(queue.drain().single()===a,"duplicate object only emitted once")
 verify(queue.offer(a)&&queue.offer(b),"equals-equal distinct roots accepted")
 val distinct=queue.drain()
 verify(distinct.size==2&&distinct.any{it===a}&&distinct.any{it===b},"identity rather than equals controls coalescing")
 queue.offer(a);queue.offer(child);queue.offer(grandchild)
 verify(queue.drain().single()===a,"queued ancestor covers descendants")
 queue.offer(grandchild);queue.offer(child);queue.offer(a)
 verify(queue.drain().single()===a,"later ancestor replaces all queued descendants")
 queue.offer(a);queue.offer(b);queue.removeCoveredBy(child)
 verify(queue.drain().size==2,"subtree removal does not remove queued ancestor")
 queue.offer(child);queue.offer(grandchild);queue.offer(b);queue.removeCoveredBy(a)
 verify(queue.drain().single()===b,"pre-draw consumes only covered pending roots")
 queue.offer(a);queue.removeCoveredBy(a)
 verify(!queue.isNotEmpty(),"pre-draw removes identical root")
 val many=List(25){Node(10+it)}
 verify(many.take(24).all{queue.offer(it)},"first 24 unrelated roots accepted")
 verify(!queue.offer(many.last()),"25th unrelated root requests full-refresh fallback")
 verify(queue.offer(many.first()),"duplicate accepted when at capacity")
 verify(queue.drain().size==24,"bounded queue retains all previously accepted roots")
 queue.offer(a);queue.offer(b);val held=refs(queue);held.forEach{it.clear()}
 verify(!queue.isNotEmpty()&&queue.drain().isEmpty(),"cleared weak referents purged without weak-map iteration")
 queue.offer(a);refs(queue).single().clear();queue.offer(b)
 verify(queue.drain().single()===b,"stale referent does not consume capacity")
 queue.offer(a);queue.offer(b);val batch=queue.drain();queue.offer(child)
 verify(batch.size==2&&queue.drain().single()===child,"enqueue after atomic drain belongs to next batch")
 queue.offer(a);queue.clear();queue.clear()
 verify(!queue.isNotEmpty(),"session clear idempotent")
 verify(runCatching{UiRefreshQueue<Node>(0,::descendant)}.isFailure,"invalid zero capacity rejected")
 val all=List(1600){Node(100+it)}
 val concurrent=UiRefreshQueue<Node>(all.size,::descendant)
 val start=CountDownLatch(1);val done=CountDownLatch(4)
 val error=AtomicReference<Throwable?>()
 val pool=Executors.newFixedThreadPool(4)
 repeat(4){worker->pool.submit {
  try {check(start.await(10,TimeUnit.SECONDS));for(index in worker until all.size step 4)check(concurrent.offer(all[index]))}
  catch(t:Throwable){error.compareAndSet(null,t)}finally{done.countDown()}
 }}
 start.countDown()
 val seen=java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Node,Boolean>())
 val deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(20)
 while(done.count>0&&System.nanoTime()<deadline)concurrent.drain().forEach{check(seen.add(it))}
 verify(done.await(10,TimeUnit.SECONDS),"concurrent producers finish while main thread drains")
 concurrent.drain().forEach{check(seen.add(it))};pool.shutdownNow()
 verify(error.get()==null&&seen.size==all.size,"1600 concurrent accepted roots delivered exactly once")
 val stress=UiRefreshQueue<Node>(24,::descendant)
 val stressStart=CountDownLatch(1);val failure=AtomicReference<Throwable?>()
 val workers=List(4){worker->Thread {
  try {check(stressStart.await(10,TimeUnit.SECONDS));repeat(6000){index->
   when((index+worker)%5){0->stress.clear();1->stress.drain();2->stress.isNotEmpty();3->stress.removeCoveredBy(a);else->stress.offer(all[index%all.size])}
  }}catch(t:Throwable){failure.compareAndSet(null,t)}
 }}
 workers.forEach{it.start()};stressStart.countDown();workers.forEach{it.join(15000)}
 verify(workers.none{it.isAlive}&&failure.get()==null,"24000 overlapping offer/drain/remove/clear operations remain safe")
 for(edition in listOf("com.phoenix.read","com.phoenix.read.oversea.gp")) {
  val owner=Activity();Hooks.reset(owner)
  val list=View().apply{parent=SingleViewPager2Container()}
  repeat(8){Hooks.onVideoScroll(list,0)}
  val idle=Hooks.idleRuns
  val pins=ProgressPin.pins
  for(state in listOf(1,1,2,2))Hooks.onVideoScroll(list,state)
  verify(ProgressPin.pins==pins+1&&ProgressPin.active===list,"$edition one pin through drag and settle")
  Hooks.onVideoScroll(View(),0)
  verify(ProgressPin.active===list,"$edition unrelated list cannot release progress")
  repeat(2){Hooks.onVideoScroll(list,0)}
  verify(ProgressPin.active == null,"$edition idle releases progress")
  println("scroll: redundant idle=$idle starts=${Hooks.starts} settles=${Hooks.idleRuns-idle}")
  Hooks.cancelVideoStateRefresh()
  Hooks.mainHandler.flush()
  Hooks.applied.clear()
  repeat(8){Hooks.refreshVideoPauseState("signal",it%2==1)}
  val queued=Hooks.mainHandler.queued()
  Hooks.mainHandler.flush()
  println("pause: immediate jobs=$queued applied=${Hooks.applied} delayed=${Hooks.mainHandler.delayed.values}")
  verify(queued==1&&Hooks.applied==listOf(true),"$edition first main-loop turn applies latest signal once without debounce")
  verify(idle==0&&Hooks.starts==1&&Hooks.idleRuns==1,"$edition redundant scroll requests do not restart settling")
  Hooks.refreshVideoPauseState("resume",false);Hooks.mainHandler.flush()
  verify(Hooks.applied==listOf(true,false),"$edition resume supersedes delayed pause recheck")
  Hooks.refreshVideoPauseState("cancel",true);Hooks.cancelVideoStateRefresh();Hooks.mainHandler.flush()
  verify(Hooks.applied.size==2&&Hooks.mainHandler.delayed.isEmpty(),"$edition cancellation removes immediate and delayed work")
  Hooks.refreshVideoPauseState("old page",true);Hooks.current=Any();Hooks.mainHandler.flush()
  verify(!Hooks.gVideoPaused,"$edition old page hint does not pause replacement")
  Hooks.cancelVideoStateRefresh()
  Hooks.reset(owner)
  Hooks.maskChecks.clear()
  Hooks.refreshVideoPauseState("initial-play",false);Hooks.mainHandler.flush()
  verify(Hooks.maskChecks.singleOrNull()===Hooks.current,"$edition first play reconciles mask with no pause transition")
  val nextHolder=Any();Hooks.current=nextHolder
  val retry=Hooks.mainHandler.delayed.keys.single()
  Hooks.mainHandler.delayed.remove(retry);retry.run()
  verify(Hooks.maskChecks.size==2&&Hooks.maskChecks.last()===nextHolder,"$edition late layout checks current holder only")
  Hooks.refreshVideoPauseState("pause",true);Hooks.mainHandler.flush()
  verify(Hooks.maskChecks.size==2,"$edition pause restore must not re-hide mask")
  Hooks.refreshVideoPauseState("resume",false);Hooks.mainHandler.flush()
  verify(Hooks.maskChecks.size==3,"$edition resume sync follows state update")
  Hooks.gMasterOn=false;Hooks.refreshVideoPauseState("disabled",false);Hooks.mainHandler.flush()
  verify(Hooks.maskChecks.size==3,"$edition disabled module does not touch mask")
  Hooks.gMasterOn=true;Hooks.cancelVideoStateRefresh()
  Hooks.reset(owner)
  val roots=List(3){View()}
  roots.forEach{check(Hooks.enqueue(it))}
  verify(owner.window.decorView.tasks.size==1,"$edition repeated requests merge into one animation callback")
  owner.window.decorView.draw()
  verify(roots.all{it.applied==1}&&!Hooks.pending(),"$edition frame consumes all local roots once")
  val parent=View();val nested=View().apply{this.parent=parent}
  Hooks.enqueue(nested);Hooks.enqueue(parent);owner.window.decorView.draw()
  verify(parent.applied==1&&nested.applied==0,"$edition frame respects parent subtree merge")
  val detached=View().apply{isAttachedToWindow=false};val wrong=View().apply{window=2}
  Hooks.enqueue(detached);Hooks.enqueue(wrong);owner.window.decorView.draw()
  verify(detached.applied==0&&wrong.applied==0,"$edition detached and other-window roots never applied")
  val next=View();val first=View().apply{afterApply={Hooks.enqueue(next)}}
  Hooks.enqueue(first);owner.window.decorView.draw()
  verify(first.applied==1&&next.applied==0&&Hooks.pending(),"$edition events raised during frame retained for next frame")
  verify(owner.window.decorView.tasks.size==1,"$edition later event schedules exactly one extra callback")
  owner.window.decorView.draw()
  verify(next.applied==1&&!Hooks.pending(),"$edition next-frame event actually processed")
  Hooks.reset(owner);val overflow=List(25){View()};overflow.forEach{Hooks.enqueue(it)};owner.window.decorView.draw()
  verify(Hooks.fullRuns==1&&!Hooks.pending(),"$edition queue overflow performs one full refresh and drains roots")
  Hooks.reset(owner);val late=View();Hooks.enqueue(late);Hooks.gUiActive=false;Hooks.clear()
  owner.window.decorView.draw()
  verify(late.applied==0&&!Hooks.pending(),"$edition paused session ignores late scheduled frame")
  Hooks.reset(owner);Hooks.enqueue(late);owner.isDestroyed=true;owner.window.decorView.draw()
  verify(late.applied==0,"$edition destroyed Activity never receives batch")
  owner.isDestroyed=false;Hooks.reset(owner);Hooks.enqueue(late)
  val threadFailure=AtomicReference<Throwable?>()
  val thread=Thread{try{Hooks.drainUiRefresh()}catch(t:Throwable){threadFailure.set(t)}}
  thread.start();thread.join(10000)
  verify(threadFailure.get()==null&&late.applied==0&&Hooks.pending(),"$edition off-main drain defers rather than touching Views")
  Hooks.mainHandler.flush()
  verify(late.applied==1&&!Hooks.pending(),"$edition deferred drain runs on main thread")
  Hooks.reset(owner);Hooks.enqueue(View());Hooks.clear();Hooks.reset(Activity())
  verify(!Hooks.pending(),"$edition window change clears old pending roots")
 }
 println("UI REFRESH $count assertions passed; JVM production drain/queue simulation, not device acceptance")
}
''',
}


def main():
    parser = argparse.ArgumentParser(description='并发弱引用队列及真实帧刷新方法回归，不启动宿主')
    parser.add_argument('--gradle-cache', type=Path, required=True)
    parser.add_argument('--minified', action='store_true')
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[1]
    source = root / 'app/src/main/kotlin/xyz/kejiyu/hongguo/hooks'
    hooks = read_hooks(source)
    spec = importlib.util.spec_from_file_location('extract', root / 'tools/run_home_channel_regression.py')
    helper = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(helper)
    methods = hooks.replace('    private fun ', '    internal fun ')
    drain = helper.method(methods, 'drainUiRefresh')
    schedule = helper.method(methods, 'scheduleUiFrame')
    events = ''.join(helper.method(methods, name) for name in ['onVideoScroll', 'refreshVideoPauseState', 'cancelVideoStateRefresh'])
    assert 'gUiPendingRoots.drain()' in drain
    assert 'gUiPendingRoots.keys' not in hooks
    assert 'gUiPendingRoots.offer(target)' in hooks
    assert 'gUiPendingRoots.removeCoveredBy(target)' in hooks
    stop = helper.method(methods, 'stopPeriodicScan')
    assert 'gUiPendingRoots.clear()' in stop
    assert 'gUiPendingRoots = UiRefreshQueue<View>' in hooks
    assert drain.index('Looper.myLooper()') < drain.index('gUiScheduled = false')
    queue = (source / 'UiRefreshQueue.kt').read_text()
    assert 'WeakHashMap' not in queue and '.toList()' not in queue
    bridge = r'''package xyz.kejiyu.hongguo.hooks
import android.app.Activity
import android.view.View
import android.os.Looper
import xyz.kejiyu.hongguo.LogUtil
internal object PreplayOverlayRecovery {fun schedule(){}}
internal object LegacySwipeViewport {fun update(view:View,state:Int) {}}
internal object ProgressPin {
 var active:View? = null
 var pins=0
 fun start(view:View){pins++;active=view}
 fun stop(view:View){if(active===view)active=null}
 fun idle(view:View){if(active===view)active=null}
}
internal object Hooks {
 var starts=0;var idleRuns=0;var gVideoPaused=false;var gVideoTransitionUntil=0L
 val gVideoScrolling=java.util.WeakHashMap<View,Boolean>()
 var videoStateRefresh:Runnable? = null
 var videoStateFallback:Boolean? = null;var videoStateFallbackHolder:java.lang.ref.WeakReference<Any>? = null
 object pauseRecovery {var session=1L}
 var current=Any();val applied=ArrayList<Boolean>()
 var gMasterOn=true;var gControlOn=true;var gPlayerOn=false;var gBottomTabsOn=false
 val maskChecks=ArrayList<Any>()
 fun syncShortVideoMask(holder:Any){maskChecks.add(holder)}
 fun pauseRestoreActive()=gVideoPaused
 fun currentShortVideoHolder():Pair<Any,Int>?=current to 0
 fun liveHolderPaused(holder:Any):Boolean? = null
 fun detectPausedFromVideoLayers():Boolean? = null
 fun setVideoPaused(paused:Boolean,reason:String){gVideoPaused=paused;applied.add(paused)}
 fun commitVideoPaused(paused:Boolean,reason:String){setVideoPaused(paused,reason)}
 fun resetManualSpeed(){starts++}
 fun isVideoEventView(view:View)=true
 fun clearNativeSpeedHold(){}
 fun cancelPendingPause(){}
 fun enqueueUiRoot(view:View?){idleRuns++}
 fun guardUiFirstDraw(view:View?){}
 val mainHandler=android.os.Handler()
 var gUiActive=true
 var gCurrentActivity:Activity?=null
 var gUiScheduled=false
 var gUiFrameRoot:java.lang.ref.WeakReference<View>?=null
 var gUiFullRefresh=false
 var fullRuns=0
 val gUiApplying=object:ThreadLocal<Boolean>() {override fun initialValue()=false}
 val gUiPendingRoots=UiRefreshQueue<View>{view,root->isDescendantOf(view,root)}
 val gUiFrameTask=Runnable{drainUiRefresh()}
 fun isDescendantOf(view:View,root:View):Boolean {
  var current=view.parent
  while(current!=null){if(current===root)return true;current=current.parent}
  return false
 }
 fun isInsideCurrentActivityDecor(view:View)=view.window==1
 fun applyUiSubtree(view:View){view.applied++;view.afterApply?.invoke()}
 fun performFullUiRefresh(){fullRuns++}
 fun pending()=gUiPendingRoots.isNotEmpty()
 fun clear(){gUiPendingRoots.clear();gUiFullRefresh=false;gUiScheduled=false}
 fun reset(activity:Activity){starts=0;idleRuns=0;clear();gCurrentActivity=activity;gUiActive=true;fullRuns=0;activity.window.decorView.tasks.clear()}
 fun enqueue(view:View):Boolean {val accepted=gUiPendingRoots.offer(view);if(!accepted)gUiFullRefresh=true;scheduleUiFrame();return accepted}
''' + events + drain + schedule + '\n}\n'
    assert 'LegacySwipeViewport.update(view, state)' in helper.method(hooks, 'onVideoScroll')
    assert 'LegacySwipeViewport.stop()' in helper.method(hooks, 'stopPeriodicScan')
    assert 'LegacySwipeViewport.stop()' in helper.method(hooks, 'applyToCurrent')
    assert 'LegacySwipeViewport.update(' not in helper.method(hooks, 'applyHomeTabReserve')
    assert 'LegacySwipeViewport.keepExpanded(' in helper.method(hooks, 'applyHomeTabReserve')
    source_text = (source / 'install/ContentHooks.kt').read_text()
    section = source_text[source_text.index('.setId("uiVideoScrollState")'):source_text.index('.setId("uiVideoHolderAttached")')]
    assert section.index('onVideoScroll(view, state)') < section.index('chain.proceed()')
    print('PASS swipe viewport drag/settle/idle, stop, toggle, native-margin refresh and before-native-scroll wiring')
    cache = args.gradle_cache / 'caches/modules-2/files-2.1'

    def jar(group, artifact, version):
        files = list((cache / group / artifact / version).rglob('*.jar'))
        assert len(files) == 1, (group, artifact, version)
        return str(files[0])

    stdlib = jar('org.jetbrains.kotlin', 'kotlin-stdlib', '2.1.0')
    compiler = ':'.join([jar('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', '2.1.0'), stdlib,
                         jar('org.jetbrains.kotlin', 'kotlin-script-runtime', '2.1.0'),
                         jar('org.jetbrains.kotlin', 'kotlin-daemon-embeddable', '2.1.0'),
                         jar('org.jetbrains.intellij.deps', 'trove4j', '1.0.20200330'),
                         jar('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.6.4'),
                         jar('org.jetbrains', 'annotations', '13.0')])
    with tempfile.TemporaryDirectory(prefix='hongguo-ui-refresh-regression-') as temp:
        work = Path(temp)
        for name, text in dict(FILES, **{'Hooks.kt': bridge}).items():
            (work / name).write_text(text)
        subprocess.run(['java', '-cp', compiler, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-nowarn',
                        '-no-stdlib', '-no-reflect', '-classpath', stdlib, '-d', str(work / 'classes')]
                       + [str(p) for p in work.glob('*.kt')] + [str(source / 'UiRefreshQueue.kt')], check=True)
        runtime = str(work / 'classes') + ':' + stdlib
        if args.minified:
            program = work / 'program.jar'
            libraries = work / 'libraries.jar'
            with zipfile.ZipFile(program, 'w') as app, zipfile.ZipFile(libraries, 'w') as lib:
                for path in (work / 'classes').rglob('*.class'):
                    name = path.relative_to(work / 'classes').as_posix()
                    destination = app if name.startswith(('xyz/kejiyu/hongguo/hooks/UiRefreshQueue',
                                                         'xyz/kejiyu/hongguo/hooks/Hooks')) else lib
                    destination.write(path, name)
            rules = work / 'rules.pro'
            rules.write_text('-dontwarn **\n-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.UiRefreshQueue { *; }\n'
                             '-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.Hooks { *; }\n')
            output = work / 'minified'
            output.mkdir()
            subprocess.run(['java', '-Xmx768m', '-cp', jar('com.android.tools.build', 'builder', '8.13.0'),
                            'com.android.tools.r8.R8', '--release', '--classfile', '--output', str(output),
                            '--lib', os.environ.get('JAVA_HOME', '/usr/lib/jvm/java-17-openjdk-arm64'),
                            '--lib', str(libraries), '--lib', stdlib, '--pg-conf', str(rules), str(program)], check=True)
            optimized = work / 'optimized.jar'
            with zipfile.ZipFile(optimized, 'w') as archive:
                for path in output.rglob('*.class'):
                    archive.write(path, path.relative_to(output).as_posix())
            runtime = str(optimized) + ':' + runtime
            print('R8 optimized production queue and extracted real frame drain')
        subprocess.run(['java', '-cp', runtime, 'xyz.kejiyu.hongguo.hooks.TestKt'], check=True)
    print('PASS pending-root enqueue/pre-draw/frame-drain/session-clear wiring')


if __name__ == '__main__':
    main()
