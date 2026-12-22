package personal.wallpaper.os4.e1.lockinput;

import android.os.Build;
import android.view.MotionEvent;
import android.view.View;
import de.robv.android.xposed.XposedBridge;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** 仅在已核实的系统构建上请求恢复原根方法的 Hook 调用边界。 */
final class NativeRootHookRecovery {
    private static final String POINTER_STAGE = "android.view.ViewRootImpl$ViewPostImeInputStage";
    private static final String QUEUED_INPUT = "android.view.ViewRootImpl$QueuedInputEvent";
    private static final String MIRROR_STUB = "com.xiaomi.mirror.MiuiMirrorStub";
    private static final String MIRROR_IMPL = "com.xiaomi.mirror.MiuiMirrorImpl";

    private NativeRootHookRecovery() { }

    static boolean matchesBuild(int sdk, String device, String incremental) {
        return sdk == 37 && "unicorn".equals(device) && "OS4.0.3.0.XLECNXM".equals(incremental);
    }

    static void request(Method cancel, NativeSystemUiHooks.Callback callback) {
        if (!matchesBuild(Build.VERSION.SDK_INT, Build.DEVICE, Build.VERSION.INCREMENTAL)) return;
        String result;
        try {
            // 旧版编译桩没有这个 LSPosed 扩展，运行时按接口签名探测。
            Method api = XposedBridge.class.getDeclaredMethod("deoptimizeMethod", Member.class);
            if (api.getReturnType() != void.class || !Modifier.isPublic(api.getModifiers())
                    || !Modifier.isStatic(api.getModifiers())) {
                throw new NoSuchMethodException();
            }
            result = requestCallers(cancel, NativeRootHookRecovery::bootClass,
                    method -> api.invoke(null, method));
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
            result = "NATIVE_HOOK_ROOT_DEOPT_UNAVAILABLE";
        }
        callback.observed(result);
    }

    interface BootClassLookup {
        Class<?> resolve(String name) throws ReflectiveOperationException;
    }

    interface Deoptimizer {
        void request(Method method) throws ReflectiveOperationException;
    }

    static String requestCallers(Method cancel, BootClassLookup lookup, Deoptimizer deoptimizer) {
        int requested = 0;
        requested += requestOne(lookup, deoptimizer, View.class.getName(),
                "dispatchPointerEvent", boolean.class, MotionEvent.class);
        requested += requestOne(lookup, deoptimizer, MIRROR_IMPL,
                "dispatchPointerEvent", boolean.class, View.class, MotionEvent.class);
        requested += requestOne(lookup, deoptimizer, MIRROR_IMPL,
                "isHandled", boolean.class, boolean.class, View.class, MotionEvent.class);
        requested += requestOne(lookup, deoptimizer, MIRROR_STUB,
                "isHandled", boolean.class, boolean.class, View.class, MotionEvent.class);
        try {
            Class<?> queuedInput = lookup.resolve(QUEUED_INPUT);
            requested += requestOne(lookup, deoptimizer, POINTER_STAGE,
                    "processPointerEvent", int.class, queuedInput);
            requested += requestOne(lookup, deoptimizer, POINTER_STAGE,
                    "onProcess", int.class, queuedInput);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
            // 缺少队列类型时仍请求实际核实的内部取消调用方。
        }
        try {
            deoptimizer.request(cancel);
            requested++;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
            // 原取消 Hook 保持注册。
        }
        if (requested == 7) return "NATIVE_HOOK_ROOT_DEOPT_REQUESTED";
        if (requested == 0) return "NATIVE_HOOK_ROOT_DEOPT_UNAVAILABLE";
        return "NATIVE_HOOK_ROOT_DEOPT_PARTIAL";
    }

    private static int requestOne(BootClassLookup lookup, Deoptimizer deoptimizer,
            String owner, String name, Class<?> result, Class<?>... arguments) {
        try {
            Class<?> type = lookup.resolve(owner);
            Method method = type.getDeclaredMethod(name, arguments);
            if (method.getDeclaringClass() != type || method.getReturnType() != result
                    || Modifier.isStatic(method.getModifiers())
                    || Modifier.isAbstract(method.getModifiers())) return 0;
            deoptimizer.request(method);
            return 1;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
            return 0;
        }
    }

    private static Class<?> bootClass(String name) throws ClassNotFoundException {
        ClassLoader boot = View.class.getClassLoader();
        Class<?> type = Class.forName(name, false, boot);
        if (type.getClassLoader() != boot) throw new ClassNotFoundException(name);
        return type;
    }
}
