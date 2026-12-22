package personal.wallpaper.os4.e1.lockinput;

import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** 仅诊断：每会话最多两个固定分类样本，不保存原始栈、视图或触摸数据，不授予输入权限。 */
final class NativeTouchPathDiagnostic {
    private final Supplier<StackTraceElement[]> stack;
    private String session="";
    private int sampled;
    NativeTouchPathDiagnostic(){this(()->Thread.currentThread().getStackTrace());}
    NativeTouchPathDiagnostic(Supplier<StackTraceElement[]> stack){this.stack=stack;}
    void sample(String token,View panel,Class<?> expectedRoot,boolean framePresent,int action,Consumer<String> sink){
        if(Looper.myLooper()!=Looper.getMainLooper())return;
        if(token==null||token.isEmpty()){session="";sampled=0;return;}
        if(!token.equals(session)){session=token;sampled=0;}
        int bit=action==MotionEvent.ACTION_DOWN?1:action==MotionEvent.ACTION_POINTER_DOWN?2:0;
        if(bit==0||(sampled&bit)!=0)return;
        sampled|=bit;
        try{
            emit(sink,bit==1?"NATIVE_PATH_SAMPLE_DOWN":"NATIVE_PATH_SAMPLE_POINTER_DOWN");
            emit(sink,framePresent?"NATIVE_PATH_FRAME_PRESENT":"NATIVE_PATH_FRAME_MISSING");
            View current=panel;int depth=0;
            for(;current!=null&&depth<32;depth++){
                if(expectedRoot!=null&&current.getClass()==expectedRoot){
                    emit(sink,"NATIVE_PATH_ROOT_EXACT");
                    NativeRootBinding.Result binding=NativeRootBinding.read(current);
                    emit(sink,binding.allowed?"NATIVE_PATH_BINDING_READY":"NATIVE_PATH_BINDING_REJECTED");
                    if(!binding.allowed)emit(sink,binding.reason);
                    break;
                }
                if(expectedRoot!=null&&current.getClass().getName().equals(expectedRoot.getName())){emit(sink,"NATIVE_PATH_ROOT_OTHER_LOADER");break;}
                if(expectedRoot!=null&&expectedRoot.isInstance(current)){emit(sink,"NATIVE_PATH_ROOT_SUBCLASS");break;}
                current=current.getParent() instanceof View?(View)current.getParent():null;
            }
            if(depth==32)emit(sink,"NATIVE_PATH_ANCESTRY_LIMIT");
            else if(current==null)emit(sink,"NATIVE_PATH_ROOT_NOT_FOUND");
            classifyStack(stack.get(),sink);
        }catch(Throwable ignored){emit(sink,"NATIVE_PATH_UNAVAILABLE");}
    }
    /** 未见根栈不等于根方法未执行；ART和Hook备份会影响可见栈。只检查固定符号。 */
    static void classifyStack(StackTraceElement[] frames,Consumer<String> sink){
        if(frames==null){emit(sink,"NATIVE_PATH_STACK_UNAVAILABLE");return;}
        boolean root=false,scene=false,framework=false,xposed=false;
        for(int i=0;i<Math.min(frames.length,96);i++){
            StackTraceElement frame=frames[i];if(frame==null)continue;
            String owner=frame.getClassName(),method=frame.getMethodName();
            root|=owner.equals("com.android.systemui.shade.NotificationShadeWindowView")&&method.equals("dispatchTouchEvent");
            scene|=owner.equals("com.android.systemui.scene.ui.view.SceneWindowRootView")&&method.equals("dispatchTouchEvent");
            framework|=owner.equals("android.view.ViewGroup")&&method.equals("dispatchTouchEvent");
            xposed|=owner.startsWith("org.lsposed.lspd.")||owner.equals("de.robv.android.xposed.XposedBridge")||owner.startsWith("LSPHooker_");
        }
        emit(sink,root?"NATIVE_PATH_STACK_ROOT_SEEN":"NATIVE_PATH_STACK_ROOT_UNSEEN");
        if(scene)emit(sink,"NATIVE_PATH_STACK_SCENE_SEEN");
        if(framework)emit(sink,"NATIVE_PATH_STACK_FRAMEWORK_SEEN");
        if(xposed)emit(sink,"NATIVE_PATH_STACK_XPOSED_SEEN");
        if(frames.length>96)emit(sink,"NATIVE_PATH_STACK_LIMIT");
    }
    private static void emit(Consumer<String> sink,String fixed){try{sink.accept(fixed);}catch(Throwable ignored){ }}
}
