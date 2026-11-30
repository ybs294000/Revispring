package com.studyapp.android.core.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle

/** Refuse an over-limit edit visibly instead of replacing the user's input with a truncated value. */
@Composable fun BoundedTextField(
    value:String,onValueChange:(String)->Unit,modifier:Modifier=Modifier,
    enabled:Boolean=true,readOnly:Boolean=false,textStyle:TextStyle=LocalTextStyle.current,
    label:(@Composable ()->Unit)?=null,supportingText:(@Composable ()->Unit)?=null,
    isError:Boolean=false,singleLine:Boolean=false,minLines:Int=1,maxLines:Int=if(singleLine)1 else Int.MAX_VALUE,
    keyboardOptions:KeyboardOptions=KeyboardOptions.Default,maxCharacters:Int,
){
    require(maxCharacters>0)
    var rejected by rememberSaveable(maxCharacters){mutableStateOf(false)}
    val supporting:(@Composable ()->Unit)?=if(rejected || supportingText!=null){{Column {
        if(rejected)Text("Input exceeds $maxCharacters characters. Your previous text was kept.",Modifier.semantics {liveRegion=LiveRegionMode.Polite})
        supportingText?.invoke()
    }}}else null
    OutlinedTextField(value,{next->if(next.length<=maxCharacters){if(!rejected || next!=value){rejected=false;onValueChange(next)}}else rejected=true},modifier=modifier,enabled=enabled,readOnly=readOnly,textStyle=textStyle,label=label,supportingText=supporting,isError=isError || rejected,singleLine=singleLine,minLines=minLines,maxLines=maxLines,keyboardOptions=keyboardOptions)
}
