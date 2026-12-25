package org.example.reachout;

import android.app.Dialog;
import android.os.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.text.*;
import android.content.DialogInterface;
import org.json.JSONObject;
import java.net.*;
import java.io.*;

/** Separate labelled editor; the full-size surface never takes keyboard focus. */
final class HandEditor extends Dialog {
    final HandWindow owner;
    final EditText field;
    final TextView send;
    final LinearLayout row;
    boolean sending, sent;
    String last="", nonce="";
    int dp(int n){return Math.round(owner.density*n);}
    HandEditor(final HandWindow h,String tint){
        super(h.service.layer,android.R.style.Theme_Material_Light_Dialog_NoActionBar);
        owner=h;
        Window win=getWindow();
        win.setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY);
        win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        win.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        win.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL);
        win.setGravity(Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        setCanceledOnTouchOutside(true);
        row=new LinearLayout(getContext());row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14),0,dp(7),0);
        int base=Color.parseColor(tint!=null&&tint.matches("#[a-fA-F0-9]{6}")?tint:"#cdd8e5");
        int ink=Color.luminance(base)<.32f?Color.WHITE:Color.rgb(19,32,50);
        GradientDrawable bg=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{base,base&0xffffff|0xec000000});
        bg.setCornerRadius(dp(28));bg.setStroke(dp(1),0x99ffffff);row.setBackground(bg);
        field=new EditText(getContext());field.setSingleLine(true);field.setTextColor(ink);field.setHintTextColor(ink&0xffffff|0xaa000000);
        field.setHint("写给对方");field.setBackground(null);field.setPadding(dp(10),0,0,0);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(500)});
        field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        field.setImeOptions(EditorInfo.IME_ACTION_SEND|EditorInfo.IME_FLAG_NO_EXTRACT_UI|EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        row.addView(field,new LinearLayout.LayoutParams(0,dp(52),1));
        send=new TextView(getContext());send.setText("↑");send.setTextSize(22);send.setGravity(Gravity.CENTER);send.setTextColor(ink);
        GradientDrawable drop=new GradientDrawable();drop.setColor(0x40ffffff);
        float r=dp(21);drop.setCornerRadii(new float[]{r,r,dp(4),dp(4),r,r,r,r});send.setBackground(drop);
        send.setContentDescription("发送给对方");row.addView(send,dp(42),dp(42));
        setContentView(row);
        send.setOnClickListener(new View.OnClickListener(){public void onClick(View v){submit();}});
        field.setOnEditorActionListener(new TextView.OnEditorActionListener(){
            public boolean onEditorAction(TextView v,int action,KeyEvent e){
                if(action==EditorInfo.IME_ACTION_SEND||(e!=null&&e.getKeyCode()==KeyEvent.KEYCODE_ENTER&&e.getAction()==KeyEvent.ACTION_DOWN)){submit();return true;}
                return false;
            }
        });
        setOnDismissListener(new DialogInterface.OnDismissListener(){public void onDismiss(DialogInterface d){
            if(h.editor!=HandEditor.this)return;
            h.editor=null;
            if(!h.closed){
                h.completeEdit(sent);h.service.restart();
            }
        }});
    }
    // onDismiss is queued. Arm the tail before the dialog loses focus.
    @Override public void dismiss(){
        if(owner!=null&&!owner.closed&&owner.editor==this&&isShowing())owner.closingInput();
        super.dismiss();
    }
    boolean ownsInput(){return isShowing()&&field.hasFocus()&&field.hasWindowFocus();}
    void open(){
        field.requestFocus();show();getWindow().setLayout(Math.min(dp(450),owner.width-dp(28)),dp(56));
        row.setScaleX(.18f);row.setAlpha(0);row.animate().alpha(1).scaleX(1).setStartDelay(135).setDuration(300);
        field.post(new Runnable(){public void run(){
            if(isShowing())getContext().getSystemService(InputMethodManager.class).showSoftInput(field,InputMethodManager.SHOW_IMPLICIT);
        }});
    }
    void submit(){
        String line=field.getText().toString().trim();
        if(line.isEmpty()||sending||!ownsInput()||owner.closed||!owner.service.allowed()||owner.obstructed())return;
        if(!line.equals(last)){last=line;nonce="hand-"+java.util.UUID.randomUUID();}
        sending=true;send.setEnabled(false);field.setCursorVisible(false);field.setFilters(new InputFilter[]{new InputFilter(){public CharSequence filter(CharSequence s,int a,int b,Spanned dest,int l,int r){return dest.subSequence(l,r);}}});
        field.animate().alpha(.15f).scaleX(.55f).translationY(dp(6)).setDuration(180);
        request(owner,this,line,nonce);
    }
    void result(boolean ok){
        if(ok){
            sent=true;owner.replyUntil=SystemClock.elapsedRealtime()+180000;
            dismiss();
        }else{
            owner.early.clear();sending=false;send.setEnabled(true);
            field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(500)});
            field.setCursorVisible(true);field.requestFocus();
            field.animate().alpha(1).scaleX(1).translationY(0).setDuration(160);
            field.setError("未确认发送，点水滴重试");
        }
    }
    static void request(final HandWindow h,final HandEditor ed,final String line,final String nonce){
        StreamService.request(h,ed,line,nonce);
    }
}
