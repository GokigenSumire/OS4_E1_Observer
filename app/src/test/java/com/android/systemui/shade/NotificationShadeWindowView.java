package com.android.systemui.shade;
public final class NotificationShadeWindowView extends android.widget.FrameLayout {
    public Object mInteractionEventHandler;
    public android.view.WindowInsets testInsets;
    public boolean fixtureWindowRoot;
    public NotificationShadeWindowView(android.content.Context context){super(context);}
    @Override public android.view.WindowInsets getRootWindowInsets(){return testInsets==null?super.getRootWindowInsets():testInsets;}
    @Override public android.view.View getRootView(){return fixtureWindowRoot?this:super.getRootView();}
    @Override public boolean dispatchTouchEvent(android.view.MotionEvent event){return super.dispatchTouchEvent(event);}
}
