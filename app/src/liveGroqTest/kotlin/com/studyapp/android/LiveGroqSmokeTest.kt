package com.studyapp.android

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.studyapp.android.features.ai.*
import com.studyapp.engine.*
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.*
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File

/** Opt-in live provider check, compiled separately and absent from default tests/release APKs. */
@RunWith(AndroidJUnit4::class) class LiveGroqSmokeTest {
    @Test fun explicitSyntheticQuizRequestUsesAndroidTlsKeystoreValidationAndRoom():Unit=runBlocking {
        val context=ApplicationProvider.getApplicationContext<Context>()
        check(BuildConfig.DEBUG && context.packageName=="com.studyapp.android.debug")
        check(InstrumentationRegistry.getArguments().getString("liveGroqSmoke")=="true")
        val handoff=File(context.noBackupFilesDir,"live-groq-key.tmp")
        check(handoff.isFile && handoff.length() in 30..200)
        val key=handoff.readText(Charsets.UTF_8).trim()
        check(handoff.delete()) // No plaintext handoff survives the start of a network request.
        check(key.matches(Regex("gsk_[A-Za-z0-9]{30,100}")))
        val deps=EntryPointAccessors.fromApplication(context,TestDependencies::class.java)
        val transport=deps.aiTransport()
        val capturing=object:AiTransport {
            override suspend fun complete(request:AiRequest,key:String):String {
                val response=transport.complete(request,key)
                check(!response.contains(key)){"Credential echo rejected"}
                // The test source is entirely synthetic; this private capture diagnoses validation failures.
                File(context.cacheDir,"live-groq-response.json").writeText(response,Charsets.UTF_8)
                try{AiAuthoring.response(response,request)}catch(error:Exception){
                    File(context.cacheDir,"live-groq-validation.txt").writeText(error.javaClass.simpleName+": "+error.message.orEmpty(),Charsets.UTF_8)
                }
                return response
            }
        }
        val ai=AiRepository(deps.database(),deps.repository(),deps.content(),deps.aiVault(),deps.aiStore(),capturing,context)
        suspend fun main(block:()->Unit)=withContext(Dispatchers.Main){block()}
        suspend fun settled(){withTimeout(100000){while(ai.state.value.working)delay(30)};assertNull(ai.state.value.error)}
        try{
            ai.resetForTests()
            withContext(Dispatchers.IO){
                deps.database().clearAllTables();deps.repository().save(Subject("live-subject","Synthetic live test"))
                deps.content().save(Note("live-source","live-subject",title="Synthetic photosynthesis",markdown="Plants use light energy to convert water and carbon dioxide into sugars and release oxygen."))
                deps.content().save(Note("live-hidden","live-subject",title="Unselected test note",markdown="UNSELECTED_SYNTHETIC_MARKER"))
            }
            ai.initialize()
            main {ai.configure(true,true,true,"openai/gpt-oss-20b",key)}
            withTimeout(10000){while(!ai.state.value.settings.enabled){assertNull(ai.state.value.error);delay(30)}}
            assertTrue("The saved credential did not reopen",key==AiKeyVault(context).read().apiKey)
            val defaults=QuizConfig(marking=Marking(2000,-500,100),hints=true)
            main {
                ai.edit {it.copy(task=AiTask.QUIZ,instruction="Create exactly one SINGLE choice question about photosynthesis, based only on the selected synthetic text. Use two answer options with exactly one correct option.",subject="live-subject",selected=listOf(ContentRef(ContentKind.NOTE,"live-source")),countText="1",includeProfile=false)}
                ai.prepare(defaults,AiStudyProfile(course="UNSELECTED_PROFILE_MARKER"))
            }
            settled();assertEquals(AiPhase.REVIEW,ai.state.value.record!!.phase)
            val outgoing=AiAuthoring.outgoing(ai.state.value.record!!.request!!)
            assertTrue(outgoing.contains("light energy"));assertFalse(outgoing.contains("UNSELECTED_SYNTHETIC_MARKER"));assertFalse(outgoing.contains("UNSELECTED_PROFILE_MARKER"));assertFalse(outgoing.contains(key))
            main {ai.send()};settled();assertEquals(AiPhase.RESULT,ai.state.value.record!!.phase);assertNotNull(ai.state.value.preview)
            assertEquals(0,withContext(Dispatchers.IO){deps.repository().snapshot().quizzes.size})
            main {ai.save()};settled();assertEquals(AiPhase.SAVED,ai.state.value.record!!.phase);assertNull(ai.state.value.diskError)
            val pack=withContext(Dispatchers.IO){deps.repository().snapshot()};Portability.validate(pack)
            val quiz=pack.quizzes.single();assertEquals(defaults,quiz.config);assertEquals(1,quiz.questions.size);assertEquals(1,pack.workspace.aiSaves.size);assertTrue(pack.attempts.isEmpty())
            val question=quiz.questions.single();assertEquals(QuestionType.SINGLE,question.type)
            val now=System.currentTimeMillis();val attempt=QuizEngine.start(quiz,now=now)
            val finished=QuizEngine.finish(QuizEngine.select(attempt,question.correctIds.single(),now+1),now+2)
            assertTrue(finished.gradeSnapshots.getValue(question.id).correct)
            assertFalse(Portability.encode(pack).contains(key));assertFalse(File(context.noBackupFilesDir,"ai-workspace-v1.json").readText(Charsets.UTF_8).contains(key))
        }finally{ai.resetForTests();if(handoff.exists())check(handoff.delete())}
        assertFalse(AiKeyVault(context).read().summary().hasKey)
        File(context.cacheDir,"live-groq-result.json").writeText(org.json.JSONObject().put("provider","Groq").put("model","openai/gpt-oss-20b").put("api",android.os.Build.VERSION.SDK_INT).put("liveNetwork",true).put("syntheticSourceOnly",true).put("task","QUIZ").put("generatedQuestions",1).put("androidTls",true).put("keystoreReopen",true).put("explicitReviewAndSave",true).put("roomReceipt",true).put("gradingPassed",true).put("keyForgotten",true).put("automaticRetries",0).toString(),Charsets.UTF_8)
    }
}
