package com.fensoft.c4;
import android.content.Context;
import android.view.View;
import android.widget.*;

/** Compact reusable physical-value comparison editor. */
final class DecodedValueFilterEditor extends LinearLayout {
    final Spinner operator;
    private final EditText first,second;
    private Runnable changed;
    private final boolean themed;
    DecodedValueFilterEditor(Context context,DecodedValueFilter initial){this(context,initial,false);}
    DecodedValueFilterEditor(Context context,DecodedValueFilter initial,boolean themed){
        super(context);this.themed=themed;setOrientation(HORIZONTAL);setGravity(android.view.Gravity.CENTER_VERTICAL);
        operator=new Spinner(context);operator.setContentDescription(I18n.t("Filtre sur la valeur décodée"));operator.setAdapter(new ArrayAdapter<String>(context,android.R.layout.simple_spinner_dropdown_item,I18n.labels(DecodedValueFilter.LABELS)){@Override public View getView(int position,View convertView,android.view.ViewGroup parent){TextView row=(TextView)super.getView(position,convertView,parent);if(themed)row.setTextColor(ThemeUi.current(context).text);return row;}});addView(operator,new LinearLayout.LayoutParams(-2,-2));
        first=input(context,I18n.t("Valeur décodée"));second=input(context,I18n.t("Valeur maximale"));addView(first,new LinearLayout.LayoutParams(0,-2,1));addView(second,new LinearLayout.LayoutParams(0,-2,1));
        setFilter(initial);
        operator.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onNothingSelected(AdapterView<?> parent){}public void onItemSelected(AdapterView<?> parent,View view,int position,long id){updateVisibility();notifyChanged();}});
        android.text.TextWatcher watcher=new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void afterTextChanged(android.text.Editable s){}public void onTextChanged(CharSequence s,int start,int before,int count){notifyChanged();}};first.addTextChangedListener(watcher);second.addTextChangedListener(watcher);
    }
    private EditText input(Context context,String hint){EditText input=new EditText(context);if(themed)ThemeUi.styleInput(input);input.setSingleLine(true);input.setTextSize(15);input.setHint(hint);input.setContentDescription(hint);input.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER|android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL|android.text.InputType.TYPE_NUMBER_FLAG_SIGNED);input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(80)});return input;}
    void setOnChanged(Runnable callback){changed=callback;}
    private void notifyChanged(){if(changed!=null)changed.run();}
    private void updateVisibility(){int position=operator.getSelectedItemPosition();first.setVisibility(position==0?GONE:VISIBLE);second.setVisibility(position==7?VISIBLE:GONE);}
    void setFilter(DecodedValueFilter filter){int selected=0;for(int i=0;i<DecodedValueFilter.OPERATORS.length;i++)if(DecodedValueFilter.OPERATORS[i].equals(filter.operator))selected=i;operator.setSelection(selected);first.setText(filter.first);second.setText(filter.second);updateVisibility();}
    DecodedValueFilter value(){return new DecodedValueFilter(DecodedValueFilter.OPERATORS[operator.getSelectedItemPosition()],first.getText().toString(),second.getText().toString());}
    boolean matches(String value){try{return value().matches(value);}catch(IllegalArgumentException e){return false;}}
}
