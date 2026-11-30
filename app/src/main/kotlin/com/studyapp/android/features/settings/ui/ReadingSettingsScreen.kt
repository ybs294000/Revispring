@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.studyapp.android.features.settings.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studyapp.android.core.ui.*
import com.studyapp.android.features.app.*
import com.studyapp.engine.*

@Composable fun ReadingSettingsScreen(state:AppState,vm:AppViewModel){
    val p=state.preferences;val r=p.reading
    var accent by rememberSaveable {mutableStateOf(p.customAccent.orEmpty())}
    var error by rememberSaveable {mutableStateOf<String?>(null)}
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        PageTitle("Reading & appearance","Reading settings apply to notes and revision sheets. Android font scaling still applies.")
        SwitchRow("AMOLED dark surfaces",p.amoled,"Uses black surfaces when dark appearance is active."){value->vm.preferences {it.copy(amoled=value)}}
        Text("Custom accent",style=MaterialTheme.typography.titleMedium)
        Text("Choose #RRGGBB or leave blank for the selected palette. We adjust the accent when necessary to keep text readable.")
        OutlinedTextField(accent,{value->if(value.length<=128){accent=value;error=null}else error="Use a color such as #1A5DB7"},label={Text("Accent color (#RRGGBB)")},singleLine=true,isError=error!=null,modifier=Modifier.fillMaxWidth())
        error?.let {Text(it,color=MaterialTheme.colorScheme.error)}
        FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            Button({try{val color=accent.takeIf {it.isNotEmpty()};color?.let(StudyAccent::parse);vm.preferences {it.copy(customAccent=color)};error=null}catch(_:IllegalArgumentException){error="Enter a color as #RRGGBB, or leave it blank."}}){Text("Apply accent")}
            TextButton({accent="";error=null;vm.preferences {it.copy(customAccent=null)}}){Text("Use palette accent")}
        }
        HorizontalDivider()
        Text("Text size · ${r.fontSp} sp",style=MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            OutlinedButton({vm.preferences {it.copy(reading=it.reading.copy(fontSp=(it.reading.fontSp-1).coerceAtLeast(14)))}},enabled=r.fontSp>14){Text("Smaller reading text")}
            OutlinedButton({vm.preferences {it.copy(reading=it.reading.copy(fontSp=(it.reading.fontSp+1).coerceAtMost(30)))}},enabled=r.fontSp<30){Text("Larger reading text")}
        }
        Text("Line spacing · ${r.lineHeightPercent}%")
        FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            OutlinedButton({vm.preferences {it.copy(reading=it.reading.copy(lineHeightPercent=(it.reading.lineHeightPercent-5).coerceAtLeast(120)))}},enabled=r.lineHeightPercent>120){Text("Closer lines")}
            OutlinedButton({vm.preferences {it.copy(reading=it.reading.copy(lineHeightPercent=(it.reading.lineHeightPercent+5).coerceAtMost(220)))}},enabled=r.lineHeightPercent<220){Text("Wider lines")}
        }
        SwitchRow("Serif reading font",r.serif,"Uses the device's serif font in notes; code and mathematics keep their own fonts."){value->vm.preferences {it.copy(reading=it.reading.copy(serif=value))}}
        Text("Maximum reading width · ${r.widthDp} dp")
        FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            listOf(480,600,720,960).forEach {width->FilterChip(r.widthDp==width,{vm.preferences {it.copy(reading=it.reading.copy(widthDp=width))}},label={Text("$width dp")})}
        }
        Surface(color=MaterialTheme.colorScheme.surfaceContainerLow){
            Text("Your study content comes first. Use focus reading in a note to hide its editing and export controls.",Modifier.padding(16.dp),fontSize=r.fontSp.sp,lineHeight=(r.fontSp*r.lineHeightPercent/100f).sp,fontFamily=if(r.serif)FontFamily.Serif else FontFamily.Default)
        }
        TextButton({vm.preferences {it.copy(reading=ReadingPreferences(),amoled=false,customAccent=null)};accent="";error=null}){Text("Reset reading & accent")}
    }
}
