package personal.wallpaper.os4.e1.lockinput;

import android.view.MotionEvent;
import android.view.View;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,manifest=Config.NONE)
public final class NativeRootHookRecoveryTest {
    static final class Mirror {
        boolean dispatchPointerEvent(View view, MotionEvent event) { return false; }
        boolean isHandled(boolean handled, View view, MotionEvent event) { return handled; }
    }

    static final class Queue { }

    static final class Stage {
        int onProcess(Queue input) { return 0; }
        int processPointerEvent(Queue input) { return 0; }
    }

    static final class WrongSignature {
        int dispatchPointerEvent(View view, MotionEvent event) { return 0; }
        static boolean isHandled(boolean handled, View view, MotionEvent event) { return handled; }
    }

    private static Class<?> lookup(String name) throws ClassNotFoundException {
        return switch (name) {
            case "android.view.View" -> View.class;
            case "android.view.ViewRootImpl$QueuedInputEvent" -> Queue.class;
            case "android.view.ViewRootImpl$ViewPostImeInputStage" -> Stage.class;
            case "com.xiaomi.mirror.MiuiMirrorStub", "com.xiaomi.mirror.MiuiMirrorImpl" -> Mirror.class;
            default -> throw new ClassNotFoundException(name);
        };
    }

    private static Method cancel() throws ReflectiveOperationException {
        return com.android.systemui.shade.NotificationShadeWindowViewController.class
                .getDeclaredMethod("cancelCurrentTouch$1");
    }

    @Test public void onlyAppliesToMeasuredSystemBuild() {
        assertTrue(NativeRootHookRecovery.matchesBuild(37,"unicorn","OS4.0.3.0.XLECNXM"));
        assertFalse(NativeRootHookRecovery.matchesBuild(36,"unicorn","OS4.0.3.0.XLECNXM"));
        assertFalse(NativeRootHookRecovery.matchesBuild(37,"another","OS4.0.3.0.XLECNXM"));
        assertFalse(NativeRootHookRecovery.matchesBuild(37,"unicorn","OS4.0.4.0.XLECNXM"));
    }

    @Test public void requestsEveryVerifiedCallerIncludingInternalCancel() throws Exception {
        List<Method> methods = new ArrayList<>();
        assertEquals("NATIVE_HOOK_ROOT_DEOPT_REQUESTED",
                NativeRootHookRecovery.requestCallers(cancel(),NativeRootHookRecoveryTest::lookup,methods::add));
        assertEquals(List.of("dispatchPointerEvent","dispatchPointerEvent","isHandled","isHandled",
                "processPointerEvent","onProcess","cancelCurrentTouch$1"),
                methods.stream().map(Method::getName).toList());
        assertEquals(cancel(),methods.get(6));
    }

    @Test public void rejectsWrongSignaturesAndPreservesOtherCallsWhenOneFails() throws Exception {
        List<Method> methods = new ArrayList<>();
        assertEquals("NATIVE_HOOK_ROOT_DEOPT_PARTIAL",
                NativeRootHookRecovery.requestCallers(cancel(),name ->
                            name.endsWith("MiuiMirrorImpl") ? WrongSignature.class : lookup(name), method -> {
                    if (method.getName().equals("onProcess")) throw new IllegalAccessException();
                    methods.add(method);
                }));
        assertEquals(4,methods.size());
        assertTrue(methods.stream().noneMatch(m -> m.getDeclaringClass() == WrongSignature.class));
        assertTrue(methods.contains(cancel()));
    }

    @Test public void unavailableApiDoesNotClaimARequest() throws Exception {
        assertEquals("NATIVE_HOOK_ROOT_DEOPT_UNAVAILABLE",
                NativeRootHookRecovery.requestCallers(cancel(),NativeRootHookRecoveryTest::lookup,
                        method -> { throw new IllegalAccessException(); }));
    }
}
