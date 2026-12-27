package jp.nicoreader;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.*;

/** Shared Android-native visual language; no new dependencies or custom font distribution. */
final class RoseUi {
 static final int PAGE=0xfffff1f4,WHITE=Color.WHITE,COMMENT=0xffffeaf0,SEGMENT=0xfff7dce7,
  PRIMARY=0xffa64e70,INK=0xff362d3a,MUTED=0xff665966,BORDER=0xffd9c0cc,
  FIELD_BORDER=0xffa18b98,DISABLED=0xfff3e3ea,DISABLED_TEXT=0xff826976,FOCUS=0xff8e3c60;
 private RoseUi(){}
 static int dp(Context c,float value){return Math.round(value*c.getResources().getDisplayMetrics().density);}
 static GradientDrawable shape(Context c,int fill,float rounding,int stroke){
  GradientDrawable shape=new GradientDrawable();shape.setColor(fill);shape.setCornerRadius(dp(c,rounding));
  if(stroke!=0)shape.setStroke(Math.max(1,dp(c,1)),stroke);
  return shape;
 }
 static LinearLayout vertical(Context c){LinearLayout v=new LinearLayout(c);v.setOrientation(LinearLayout.VERTICAL);return v;}
 static void add(LinearLayout parent,View child,int top,int bottom){
  LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,LinearLayout.LayoutParams.WRAP_CONTENT);
  p.topMargin=dp(parent.getContext(),top);p.bottomMargin=dp(parent.getContext(),bottom);parent.addView(child,p);
 }
 static LinearLayout card(LinearLayout parent,int pad){
  Context c=parent.getContext(); LinearLayout card=vertical(c);card.setBackground(shape(c,WHITE,24,0));
  int p=dp(c,pad);card.setPadding(p,p,p,p);add(parent,card,0,12);return card;
 }
 static TextView text(Context c,String value,float size,boolean emphasized){
  TextView t=new TextView(c);t.setText(value);t.setTextColor(INK);t.setTextSize(size);
  t.setTypeface(Typeface.create(emphasized?"sans-serif-medium":"sans-serif",Typeface.NORMAL));
  t.setLineSpacing(dp(c,2),1f);return t;
 }
 static void heading(TextView t,float size){t.setTextSize(size);t.setTextColor(INK);t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));}
 static void button(Button b,boolean primary){
  Context c=b.getContext();b.setAllCaps(false);b.setTextSize(15);b.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
  b.setTextColor(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{}},
   new int[]{DISABLED_TEXT,primary?Color.WHITE:FOCUS}));
  StateListDrawable states=new StateListDrawable();
  states.addState(new int[]{-android.R.attr.state_enabled},shape(c,DISABLED,24,0));
  states.addState(new int[]{android.R.attr.state_focused},shape(c,primary?FOCUS:COMMENT,24,FOCUS));
  states.addState(new int[]{},shape(c,primary?PRIMARY:WHITE,24,primary?0:PRIMARY));
  b.setBackground(new RippleDrawable(ColorStateList.valueOf(primary?0x33ffffff:0x228e3c60),states,null));
  b.setStateListAnimator(null);b.setElevation(0);b.setMinimumHeight(dp(c,48));b.setMinHeight(dp(c,48));
  b.setMinimumWidth(0);b.setMinWidth(0);b.setPadding(dp(c,16),dp(c,10),dp(c,16),dp(c,10));
  b.setGravity(Gravity.CENTER);b.setSingleLine(false);
 }
 static void detailButton(Button b){
  Context c=b.getContext();b.setTextColor(INK);
  StateListDrawable states=new StateListDrawable();
  states.addState(new int[]{android.R.attr.state_focused},shape(c,COMMENT,20,FOCUS));
  states.addState(new int[]{},shape(c,WHITE,20,0));
  b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x228e3c60),states,null));
 }
 static RadioButton segment(RadioGroup group,String title){
  Context c=group.getContext();RadioButton r=new RadioButton(c);r.setId(View.generateViewId());r.setText(title);
  r.setButtonDrawable((Drawable)null);r.setGravity(Gravity.CENTER);r.setTextSize(14);
  r.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));r.setMinHeight(dp(c,48));r.setMinimumHeight(dp(c,48));
  r.setPadding(dp(c,4),dp(c,6),dp(c,4),dp(c,6));r.setSingleLine(false);
  r.setTextColor(new ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},new int[]{Color.WHITE,INK}));
  StateListDrawable states=new StateListDrawable();
  states.addState(new int[]{android.R.attr.state_checked},shape(c,PRIMARY,20,0));
  states.addState(new int[]{android.R.attr.state_focused},shape(c,COMMENT,20,FOCUS));
  states.addState(new int[]{},shape(c,Color.TRANSPARENT,20,0));
  r.setBackground(new RippleDrawable(ColorStateList.valueOf(0x228e3c60),states,null));
  group.addView(r,new RadioGroup.LayoutParams(0,RadioGroup.LayoutParams.MATCH_PARENT,1f));return r;
 }
 static void field(EditText e){
  Context c=e.getContext();e.setTextColor(INK);e.setHintTextColor(MUTED);e.setTextSize(16);
  e.setTypeface(Typeface.create("sans-serif",Typeface.NORMAL));e.setMinHeight(dp(c,48));
  StateListDrawable states=new StateListDrawable();
  states.addState(new int[]{-android.R.attr.state_enabled},shape(c,DISABLED,14,BORDER));
  states.addState(new int[]{android.R.attr.state_focused},shape(c,WHITE,14,FOCUS));
  states.addState(new int[]{},shape(c,0xfffff9fa,14,FIELD_BORDER));
  e.setBackground(states);e.setPadding(dp(c,12),dp(c,10),dp(c,12),dp(c,10));
 }
 static void checkbox(CheckBox b){
  Context c=b.getContext();b.setTextColor(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{}},new int[]{DISABLED_TEXT,INK}));
  b.setTextSize(14);b.setMinimumHeight(dp(c,48));b.setPadding(dp(c,2),dp(c,4),dp(c,2),dp(c,4));
  b.setButtonTintList(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{android.R.attr.state_checked},new int[]{}},
   new int[]{BORDER,PRIMARY,MUTED}));
 }
 static void spinner(Spinner s){
  Context c=s.getContext();s.setMinimumHeight(dp(c,48));s.setPadding(dp(c,10),dp(c,4),dp(c,10),dp(c,4));s.setBackgroundTintList(ColorStateList.valueOf(PRIMARY));
 }
 static void applySystemBars(Activity a){
  a.getWindow().setStatusBarColor(PAGE);a.getWindow().setNavigationBarColor(PAGE);
  a.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
  // Decor installation can be deferred until after onCreate; never query its controller prematurely.
  View decor=a.getWindow().getDecorView();
  if(android.os.Build.VERSION.SDK_INT>=30){
   decor.post(()->{
    android.view.WindowInsetsController c=decor.getWindowInsetsController();
    if(c!=null)c.setSystemBarsAppearance(android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
   });
  }else decor.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
 }
}
