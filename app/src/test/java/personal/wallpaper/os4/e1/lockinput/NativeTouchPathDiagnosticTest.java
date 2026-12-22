package personal.wallpaper.os4.e1.lockinput;

import android.view.View;
import android.widget.FrameLayout;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/** 分类与限额检查，不证明ART真实调用路径或手势恢复。 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,manifest=Config.NONE,qualifiers="w1200dp-h2400dp-mdpi")
public final class NativeTouchPathDiagnosticTest {
    private NativeRootBindingTest.Fixture fixture;
    private NativeTouchPathDiagnostic probe;
    private final List<String> reports=new ArrayList<>();
    private final AtomicInteger stacks=new AtomicInteger();
    @Before public void before()throws Exception{
        fixture=new NativeRootBindingTest.Fixture();fixture.before();
        probe=new NativeTouchPathDiagnostic(()->{stacks.incrementAndGet();return new StackTraceElement[0];});
    }
    private void sample(String token,int action,boolean frame){probe.sample(token,fixture.panelView,fixture.root.getClass(),frame,action,reports::add);}
    @Test public void disabledAndMoveEventsDoNotReadStackOrPublish(){sample(null,0,false);sample("",5,false);sample("a",2,false);sample("a",1,false);assertTrue(reports.isEmpty());assertEquals(0,stacks.get());}
    @Test public void eachSessionHasAtMostOneDownAndOnePointerDownSample(){for(int i=0;i<100;i++){sample("a",0,false);sample("a",5,false);}assertEquals(2,stacks.get());assertEquals(1,java.util.Collections.frequency(reports,"NATIVE_PATH_SAMPLE_DOWN"));assertEquals(1,java.util.Collections.frequency(reports,"NATIVE_PATH_SAMPLE_POINTER_DOWN"));sample("b",0,false);assertEquals(3,stacks.get());}
    @Test public void stoppingDiscardsPreviousSamplingToken(){sample("a",0,false);sample(null,0,false);sample("a",0,false);assertEquals(2,stacks.get());}
    @Test public void exactLiveGraphIsReportedWithoutCreatingGestureFrames(){sample("a",0,false);assertTrue(reports.contains("NATIVE_PATH_ROOT_EXACT"));assertTrue(reports.contains("NATIVE_PATH_BINDING_READY"));assertTrue(reports.contains("NATIVE_PATH_FRAME_MISSING"));assertFalse(reports.contains("NATIVE_PATH_FRAME_PRESENT"));}
    @Test public void synchronousRootFrameIsDistinguished(){sample("a",0,true);assertTrue(reports.contains("NATIVE_PATH_FRAME_PRESENT"));assertFalse(reports.contains("NATIVE_PATH_FRAME_MISSING"));}
    @Test public void brokenBindingCannotBeReportedReady(){fixture.window.mView=new View(fixture.root.getContext());sample("a",0,false);assertTrue(reports.contains("NATIVE_PATH_BINDING_REJECTED"));assertTrue(reports.contains("NATIVE_ROOT_WINDOW_BINDING"));assertFalse(reports.contains("NATIVE_PATH_BINDING_READY"));}
    @Test public void detachedPanelReportsNoRoot(){fixture.root.removeView(fixture.panelView);sample("a",0,false);assertTrue(reports.contains("NATIVE_PATH_ROOT_NOT_FOUND"));assertFalse(reports.contains("NATIVE_PATH_ROOT_EXACT"));}
    @Test public void ancestorTraversalHasHardDepthLimit(){
        FrameLayout root=new FrameLayout(fixture.root.getContext()),parent=root;
        for(int i=0;i<40;i++){FrameLayout child=new FrameLayout(root.getContext());parent.addView(child);parent=child;}
        probe.sample("a",parent,fixture.root.getClass(),false,0,reports::add);assertTrue(reports.contains("NATIVE_PATH_ANCESTRY_LIMIT"));assertFalse(reports.contains("NATIVE_PATH_ROOT_NOT_FOUND"));
    }
    @Test public void subclassesAreNotReportedAsExactBinding(){probe.sample("a",fixture.panelView,FrameLayout.class,false,0,reports::add);assertTrue(reports.contains("NATIVE_PATH_ROOT_SUBCLASS"));assertFalse(reports.contains("NATIVE_PATH_BINDING_READY"));}
    @Test public void identicalClassNameFromAnotherLoaderCannotBeReportedAsExact()throws Exception{
        ClassLoader parent=fixture.root.getClass().getClassLoader();String name=fixture.root.getClass().getName();
        Class<?> other=new ClassLoader(parent){Class<?> copy()throws Exception{try(java.io.InputStream input=parent.getResourceAsStream(name.replace('.','/')+".class")){byte[] bytes=input.readAllBytes();return defineClass(name,bytes,0,bytes.length);}}}.copy();
        assertNotSame(fixture.root.getClass(),other);probe.sample("a",fixture.panelView,other,false,0,reports::add);assertTrue(reports.contains("NATIVE_PATH_ROOT_OTHER_LOADER"));assertFalse(reports.contains("NATIVE_PATH_ROOT_EXACT"));assertFalse(reports.contains("NATIVE_PATH_BINDING_READY"));
    }
    @Test public void offMainThreadDoesNotPublishOrReadStack()throws Exception{Thread worker=new Thread(()->sample("a",0,false));worker.start();worker.join();assertTrue(reports.isEmpty());assertEquals(0,stacks.get());sample("a",0,false);assertEquals(1,stacks.get());}
    @Test public void stackFailureIsContainedAndDoesNotRetryEveryTouch(){NativeTouchPathDiagnostic failing=new NativeTouchPathDiagnostic(()->{throw new IllegalStateException("private information");});for(int i=0;i<10;i++)failing.sample("a",fixture.panelView,fixture.root.getClass(),false,0,reports::add);assertEquals(1,java.util.Collections.frequency(reports,"NATIVE_PATH_UNAVAILABLE"));assertFalse(reports.toString().contains("private"));}
    @Test public void reportingFailureDoesNotEscape(){probe.sample("a",fixture.panelView,fixture.root.getClass(),false,0,value->{throw new IllegalStateException();});assertEquals(1,stacks.get());}
    @Test public void stackMappingOnlyExportsFixedRegisteredCodes(){
        StackTraceElement[] frames={frame("private.notification.Content","secret"),frame("com.android.systemui.shade.NotificationShadeWindowView","dispatchTouchEvent"),frame("com.android.systemui.scene.ui.view.SceneWindowRootView","dispatchTouchEvent"),frame("android.view.ViewGroup","dispatchTouchEvent"),frame("org.lsposed.lspd.impl.LSPosedBridge","handleHookedMethod")};
        NativeTouchPathDiagnostic.classifyStack(frames,reports::add);
        for(String name:new String[]{"NATIVE_PATH_STACK_ROOT_SEEN","NATIVE_PATH_STACK_SCENE_SEEN","NATIVE_PATH_STACK_FRAMEWORK_SEEN","NATIVE_PATH_STACK_XPOSED_SEEN"})assertTrue(name,reports.contains(name));
        for(String name:reports){assertTrue(NativeInputDetail.valid(NativeInputDetail.code(name)));assertFalse(NativeInputDetail.isRelayResult(NativeInputDetail.code(name)));}assertFalse(reports.toString().contains("private"));
    }
    @Test public void matchingMethodOnUnknownOwnerDoesNotImplyRoot(){NativeTouchPathDiagnostic.classifyStack(new StackTraceElement[]{frame("another.Root","dispatchTouchEvent"),frame("com.android.systemui.shade.NotificationShadeWindowView","anotherMethod"),null},reports::add);assertEquals(List.of("NATIVE_PATH_STACK_ROOT_UNSEEN"),reports);}
    @Test public void truncatedAndUnavailableStacksRemainExplicit(){StackTraceElement[] frames=new StackTraceElement[97];frames[96]=frame("com.android.systemui.shade.NotificationShadeWindowView","dispatchTouchEvent");NativeTouchPathDiagnostic.classifyStack(frames,reports::add);assertTrue(reports.contains("NATIVE_PATH_STACK_ROOT_UNSEEN"));assertTrue(reports.contains("NATIVE_PATH_STACK_LIMIT"));assertFalse(reports.contains("NATIVE_PATH_STACK_ROOT_SEEN"));reports.clear();NativeTouchPathDiagnostic.classifyStack(null,reports::add);assertEquals(List.of("NATIVE_PATH_STACK_UNAVAILABLE"),reports);}
    private static StackTraceElement frame(String owner,String method){return new StackTraceElement(owner,method,"private-file",123);}
}
