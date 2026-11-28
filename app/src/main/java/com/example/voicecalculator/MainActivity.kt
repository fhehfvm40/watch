package com.example.voicecalculator

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import java.util.Locale
import kotlin.math.*

class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private var speechRecognizer: SpeechRecognizer? = null

    // 상태 관리용 State
    private var transcriptState = mutableStateOf("마이크를 누르고 말하세요")
    private var formulaState = mutableStateOf("")
    private var resultState = mutableStateOf("0")
    private var isListeningState = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)

        // 마이크 권한 요청
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 101)
        }

        // 구글 팝업 없는 인앱 음성 인식기 초기화
        initSpeechRecognizer()

        setContent {
            VoiceCalculatorApp(
                transcript = transcriptState.value,
                formula = formulaState.value,
                resultText = resultState.value,
                isListening = isListeningState.value,
                onMicClick = { toggleListening() }
            )
        }
    }

    private fun initSpeechRecognizer() {
        if (SpeechRecognizer.isRecognitionAvailable(this)) {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        isListeningState.value = true
                        transcriptState.value = "듣고 있어요..."
                    }

                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}

                    override fun onEndOfSpeech() {
                        isListeningState.value = false
                    }

                    override fun onError(error: Int) {
                        isListeningState.value = false
                        transcriptState.value = "다시 말씀해 주세요"
                    }

                    override fun onResults(results: Bundle?) {
                        isListeningState.value = false
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val spokenText = matches?.firstOrNull()
                        if (!spokenText.isNullOrBlank()) {
                            transcriptState.value = spokenText
                            val (f, r, v) = processVoiceInput(spokenText)
                            formulaState.value = f
                            resultState.value = r
                            tts?.speak(v, TextToSpeech.QUEUE_FLUSH, null, null)
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
            }
        }
    }

    private fun toggleListening() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 101)
            return
        }

        if (isListeningState.value) {
            speechRecognizer?.stopListening()
            isListeningState.value = false
        } else {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ko-KR")
            }
            speechRecognizer?.startListening(intent)
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale.KOREAN
        }
    }

    override fun onDestroy() {
        speechRecognizer?.destroy()
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}

@Composable
fun VoiceCalculatorApp(
    transcript: String,
    formula: String,
    resultText: String,
    isListening: Boolean,
    onMicClick: () -> Unit
) {
    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0B0F19))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = transcript,
                color = if (isListening) Color(0xFFEF4444) else Color(0xFF94A3B8),
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                maxLines = 2,
                modifier = Modifier.fillMaxWidth()
            )

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (formula.isNotEmpty()) {
                    Text(
                        text = formula,
                        color = Color(0xFF64748B),
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = resultText,
                    color = Color.White,
                    fontSize = if (resultText.length > 8) 20.sp else 28.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
            }

            // 원형 마이크 버튼 (듣는 중일 때 빨간색으로 변경, 구글 화면 안 뜸)
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(if (isListening) Color(0xFFDC2626) else Color(0xFF2563EB))
                    .clickable { onMicClick() },
                contentAlignment = Alignment.Center
            ) {
                Text(text = "🎤", fontSize = 24.sp)
            }
        }
    }
}

data class CalculationResult(val formula: String, val result: String, val voice: String)
const val PYEONG_TO_M2 = 3.305785

fun processVoiceInput(input: String): CalculationResult {
    val text = input.trim()

    // 1. 가로/세로 m 평수 계산 (예: "가로 4m 세로 3m 몇 평?")
    val whRegex = "(?:가로\\s*([0-9.]+|[가-힣]+).*?세로\\s*([0-9.]+|[가-힣]+))|(?:세로\\s*([0-9.]+|[가-힣]+).*?가로\\s*([0-9.]+|[가-힣]+))".toRegex()
    val whMatch = whRegex.find(text)
    if (whMatch != null) {
        val wStr = whMatch.groupValues[1].ifEmpty { whMatch.groupValues[4] }
        val hStr = whMatch.groupValues[2].ifEmpty { whMatch.groupValues[3] }
        val w = parseKoreanNumber(wStr)
        val h = parseKoreanNumber(hStr)
        if (w > 0 && h > 0) {
            val areaM2 = (w * h * 100).roundToInt() / 100.0
            val pyeong = (areaM2 / PYEONG_TO_M2 * 100).roundToInt() / 100.0
            return CalculationResult("가로 ${w}m × 세로 ${h}m (${areaM2}㎡)", "${pyeong}평", "가로 ${w}미터 세로 ${h}미터는 ${areaM2} 제곱미터이며, 약 ${pyeong}평입니다.")
        }
    }

    // 2. 평수 ⇄ 제곱미터 변환
    if (text.contains("몇 평") || text.contains("몇평")) {
        val m2Regex = "([0-9.]+|[가-힣]+)\\s*(?:제곱미터|미터|헤베|m2|M2)".toRegex()
        val mMatch = m2Regex.find(text)
        if (mMatch != null) {
            val num = parseKoreanNumber(mMatch.groupValues[1])
            if (num > 0) {
                val pyeong = (num / PYEONG_TO_M2 * 100).roundToInt() / 100.0
                return CalculationResult("${num}㎡ ➔", "${pyeong}평", "${num} 제곱미터는 약 ${pyeong}평입니다.")
            }
        }
    } else {
        val pyeongRegex = "([0-9.]+|[가-힣]+)\\s*평".toRegex()
        val pMatch = pyeongRegex.find(text)
        if (pMatch != null && !text.contains("더하기") && !text.contains("곱하기")) {
            val num = parseKoreanNumber(pMatch.groupValues[1])
            if (num > 0) {
                val m2 = (num * PYEONG_TO_M2 * 100).roundToInt() / 100.0
                return CalculationResult("${num}평 ➔", "${m2}㎡", "${num}평은 약 ${m2} 제곱미터입니다.")
            }
        }
    }

    // 3. 원 계산 (반지름, 지름)
    val radRegex = "(?:반지름|반경)\\s*([0-9.]+|[가-힣]+)".toRegex()
    val radMatch = radRegex.find(text)
    if (radMatch != null) {
        val r = parseKoreanNumber(radMatch.groupValues[1])
        if (r > 0) {
            val area = (PI * r * r * 100).roundToInt() / 100.0
            val circum = (2 * PI * r * 100).roundToInt() / 100.0
            return CalculationResult("반지름 $r (둘레 $circum)", "넓이 $area", "반지름 ${r}인 원의 넓이는 약 ${area}입니다.")
        }
    }

    val diaRegex = "지름\\s*([0-9.]+|[가-힣]+)".toRegex()
    val diaMatch = diaRegex.find(text)
    if (diaMatch != null) {
        val d = parseKoreanNumber(diaMatch.groupValues[1])
        if (d > 0) {
            val r = d / 2.0
            val area = (PI * r * r * 100).roundToInt() / 100.0
            return CalculationResult("지름 $d (반지름 $r)", "넓이 $area", "지름 ${d}인 원의 반지름은 ${r}이며 넓이는 약 ${area}입니다.")
        }
    }

    return evaluateMathExpression(text)
}

fun parseKoreanNumber(raw: String): Double {
    val s = raw.replace(",", "").trim()
    s.toDoubleOrNull()?.let { return it }

    val smallMap = mapOf(
        "영" to 0, "공" to 0, "일" to 1, "하나" to 1,
        "이" to 2, "둘" to 2, "삼" to 3, "셋" to 3,
        "사" to 4, "넷" to 4, "오" to 5, "육" to 6,
        "칠" to 7, "팔" to 8, "구" to 9
    )
    val unitMap = mapOf(
        "조" to 1_000_000_000_000.0,
        "억" to 100_000_000.0,
        "만" to 10_000.0,
        "천" to 1_000.0,
        "백" to 100.0,
        "십" to 10.0
    )

    var result = 0.0
    var currentSmall = 0.0
    var currentSection = 0.0

    val regex = "([0-9.]+|[가-힣])".toRegex()
    val matches = regex.findAll(s)

    for (m in matches) {
        val part = m.value
        val numVal = part.toDoubleOrNull()
        if (numVal != null) {
            currentSmall = numVal
        } else if (smallMap.containsKey(part)) {
            currentSmall = smallMap[part]!!.toDouble()
        } else if (unitMap.containsKey(part)) {
            val unit = unitMap[part]!!
            if (unit >= 100_000_000) {
                currentSection += if (currentSmall == 0.0) 1.0 else currentSmall
                result += currentSection * unit
                currentSection = 0.0
                currentSmall = 0.0
            } else if (unit == 10_000.0) {
                currentSection += if (currentSmall == 0.0) 1.0 else currentSmall
                result += currentSection * unit
                currentSection = 0.0
                currentSmall = 0.0
            } else {
                currentSection += (if (currentSmall == 0.0) 1.0 else currentSmall) * unit
                currentSmall = 0.0
            }
        }
    }
    result += currentSection + currentSmall
    return if (result == 0.0) 1.0 else result
}

fun evaluateMathExpression(input: String): CalculationResult {
    var s = input.replace(",", "")
    s = s.replace("는 뭐야", "").replace("얼마야", "").replace("계산해줘", "").replace("는", "")
    s = s.replace("원", "").replace("개", "").replace("명", "")

    s = s.replace("곱하기", "*").replace("곱해", "*").replace("배", "*").replace("x", "*")
    s = s.replace("더하기", "+").replace("더해", "+").replace("플러스", "+")
    s = s.replace("빼기", "-").replace("마이너스", "-").replace("빼", "-")
    s = s.replace("나누기", "/").replace("나눠", "/")

    val opRegex = "[+\\-*/]".toRegex()
    val opMatch = opRegex.find(s) ?: return CalculationResult("", "다시 말씀해 주세요", "수식을 이해하지 못했습니다.")

    val op = opMatch.value
    val parts = s.split(op)
    if (parts.size >= 2) {
        val num1 = parseKoreanNumber(parts[0])
        val num2 = parseKoreanNumber(parts[1])

        val ans = when (op) {
            "+" -> num1 + num2
            "-" -> num1 - num2
            "*" -> num1 * num2
            "/" -> if (num2 != 0.0) num1 / num2 else 0.0
            else -> 0.0
        }

        val displayAns = if (ans % 1.0 == 0.0) String.format("%,d", ans.toLong()) else String.format("%.2f", ans)
        val opSymbol = when (op) { "*" -> "×"; "/" -> "÷"; else -> op }

        return CalculationResult(
            formula = "${parts[0].trim()} $opSymbol ${parts[1].trim()} =",
            result = displayAns,
            voice = "정답은 ${displayAns}입니다."
        )
    }

    return CalculationResult("", "계산 불가", "계산할 수 없습니다.")
}
