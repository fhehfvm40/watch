package com.example.voicecalculator

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import java.util.Locale
import kotlin.math.*

class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)

        setContent {
            VoiceCalculatorApp(
                onSpeak = { text -> speak(text) }
            )
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale.KOREAN
        }
    }

    private fun speak(text: String) {
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, null)
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}

@Composable
fun VoiceCalculatorApp(onSpeak: (String) -> Unit) {
    var transcript by remember { mutableStateOf("버튼을 누르고 말하세요") }
    var formula by remember { mutableStateOf("") }
    var resultText by remember { mutableStateOf("0") }

    // Wear OS 시스템 음성 인식기 런처
    val speechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spokenText = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spokenText.isNullOrBlank()) {
                transcript = spokenText
                val (calcFormula, calcResult, voiceMsg) = processVoiceInput(spokenText)
                formula = calcFormula
                resultText = calcResult
                onSpeak(voiceMsg)
            }
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0B0F19))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // 상단: 음성 인식된 텍스트
            Text(
                text = transcript,
                color = Color(0xFF94A3B8),
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                maxLines = 2,
                modifier = Modifier.fillMaxWidth()
            )

            // 중앙: 수식 및 계산 결과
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
                    fontSize = if (resultText.length > 8) 22.sp else 30.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
            }

            // 하단: 마이크 버튼
            Button(
                onClick = {
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ko-KR")
                        putExtra(RecognizerIntent.EXTRA_PROMPT, "계산식을 말씀하세요")
                    }
                    speechLauncher.launch(intent)
                },
                modifier = Modifier.size(56.dp),
                colors = ButtonDefaults.primaryButtonColors(
                    backgroundColor = Color(0xFF2563EB)
                )
            ) {
                Text(text = "🎤", fontSize = 22.sp)
            }
        }
    }
}

// ==========================================
// 음성 수식 계산 엔진 (사칙연산, 평수, 원 계산)
// ==========================================

data class CalculationResult(
    val formula: String,
    val result: String,
    val voice: String
)

const val PYEONG_TO_M2 = 3.305785

fun processVoiceInput(input: String): CalculationResult {
    var text = input.trim()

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
            return CalculationResult(
                formula = "가로 ${w}m × 세로 ${h}m (${areaM2}㎡)",
                result = "${pyeong}평",
                voice = "가로 ${w}미터 세로 ${h}미터는 ${areaM2} 제곱미터이며, 약 ${pyeong}평입니다."
            )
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
                return CalculationResult(
                    formula = "${num}㎡ ➔",
                    result = "${pyeong}평",
                    voice = "${num} 제곱미터는 약 ${pyeong}평입니다."
                )
            }
        }
    } else {
        val pyeongRegex = "([0-9.]+|[가-힣]+)\\s*평".toRegex()
        val pMatch = pyeongRegex.find(text)
        if (pMatch != null && !text.contains("더하기") && !text.contains("곱하기")) {
            val num = parseKoreanNumber(pMatch.groupValues[1])
            if (num > 0) {
                val m2 = (num * PYEONG_TO_M2 * 100).roundToInt() / 100.0
                return CalculationResult(
                    formula = "${num}평 ➔",
                    result = "${m2}㎡",
                    voice = "${num}평은 약 ${m2} 제곱미터입니다."
                )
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
            return CalculationResult(
                formula = "반지름 $r (둘레 $circum)",
                result = "넓이 $area",
                voice = "반지름 ${r}인 원의 넓이는 약 ${area}입니다."
            )
        }
    }

    val diaRegex = "지름\\s*([0-9.]+|[가-힣]+)".toRegex()
    val diaMatch = diaRegex.find(text)
    if (diaMatch != null) {
        val d = parseKoreanNumber(diaMatch.groupValues[1])
        if (d > 0) {
            val r = d / 2.0
            val area = (PI * r * r * 100).roundToInt() / 100.0
            return CalculationResult(
                formula = "지름 $d (반지름 $r)",
                result = "넓이 $area",
                voice = "지름 ${d}인 원의 반지름은 ${r}이며 넓이는 약 ${area}입니다."
            )
        }
    }

    // 4. 일반 사칙연산 (대단위 만, 억, 조 및 곱하기 지원)
    return evaluateMathExpression(text)
}

fun parseKoreanNumber(raw: String): Double {
    var s = raw.replace(",", "").trim()
    s.toDoubleOrNull()?.let { return it }

    val smallMap = mapOf(
        '영' to 0, '공' to 0, '일' to 1, '하나' to 1,
        '이' to 2, '둘' to 2, '삼' to 3, '셋' to 3,
        '사' to 4, '넷' to 4, '오' to 5, '육' to 6,
        '칠' to 7, '팔' to 8, '구' to 9
    )
    val unitMap = mapOf(
        '조' to 1_000_000_000_000.0,
        '억' to 100_000_000.0,
        '만' to 10_000.0,
        '천' to 1_000.0,
        '백' to 100.0,
        '십' to 10.0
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
        } else if (part.length == 1 && smallMap.containsKey(part[0])) {
            currentSmall = smallMap[part[0]]!!.toDouble()
        } else if (part.length == 1 && unitMap.containsKey(part[0])) {
            val unit = unitMap[part[0]]!!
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

    // 연산자 기준 분리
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
