package org.example.reachout.desk;

import android.app.*;
import android.os.Bundle;
import android.widget.*;
import android.content.DialogInterface;

/** Local-only controls. Values are submitted as bounded primitives. */
final class Options {
    final Bundle data=new Bundle();
    private Spinner list(LinearLayout p,String... labels){
        Spinner s=new Spinner(p.getContext());
        s.setAdapter(new ArrayAdapter<String>(p.getContext(),android.R.layout.simple_spinner_dropdown_item,labels));
        p.addView(s);
        return s;
    }
    void show(Activity a){
        ScrollView scroll=new ScrollView(a);
        LinearLayout panel=new LinearLayout(a);panel.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(panel);
        final Spinner shape=list(panel,"圆","耳朵","长耳","心","云","幽灵","星");
        final Spinner eye=list(panel,"圆眼","弯眼","眯眼");
        final Spinner mouth=list(panel,"微笑","小嘴","抿嘴");
        shape.setSelection(data.getInt("shape",0));eye.setSelection(data.getInt("eye",0));mouth.setSelection(data.getInt("mouth",0));
        final EditText color=new EditText(a);color.setSingleLine(true);color.setHint("#RRGGBB");
        color.setText(data.getString("col","#FFD1DC"));panel.addView(color);
        final EditText replies=new EditText(a);replies.setMinLines(3);
        replies.setHint("可选，每行一条：poke:文字 或 up:文字");
        replies.setText(data.getString("then",""));replies.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(1000)});
        panel.addView(replies);
        new AlertDialog.Builder(a).setTitle("自捏外观与本轮回应").setView(scroll)
            .setPositiveButton("使用",new DialogInterface.OnClickListener(){
                public void onClick(DialogInterface dialog,int which){
                    data.putInt("shape",shape.getSelectedItemPosition());data.putInt("eye",eye.getSelectedItemPosition());
                    data.putInt("mouth",mouth.getSelectedItemPosition());
                    String c=color.getText().toString().trim();
                    data.putString("col",c.matches("#[a-fA-F0-9]{6}")?c:"#FFD1DC");
                    data.putString("then",replies.getText().toString());
                }
            }).setNegativeButton("取消",null).show();
    }
}
