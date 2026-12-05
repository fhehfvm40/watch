package com.example.voicecalculator

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.*

// 계산 기록 데이터 모델
data class HistoryItem(
    val id: Long = System.currentTimeMillis(),
    val formula: String,
    val result: String,
    val time: String
)

// SharedPreferences를 활용한 영구 저장소 매니저
object HistoryManager {
    private const val PREF_NAME = "calc_history_pref"
    private const val KEY_HISTORY = "history_list"

    fun load(context: Context): List<HistoryItem> {
        val sp = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val jsonStr = sp.getString(KEY_HISTORY, "[]") ?: "[]"
        val list = mutableListOf<HistoryItem>()
        try {
            val arr = JSONArray(jsonStr)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    HistoryItem(
                        id = obj.optLong("id", System.currentTimeMillis()),
                        formula = obj.optString("formula", ""),
                        result = obj.optString("result", ""),
                        time = obj.optString("time", "")
                    )
                )
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return list
    }

    fun saveItem(context: Context, formula: String, result: String): List<HistoryItem> {
        val current = load(context).toMutableList()
        val timeFormat = SimpleDateFormat("MM/dd HH:mm", Locale.KOREA)
        val newItem = HistoryItem(
            id = System.currentTimeMillis(),
            formula = formula,
            result = result,
            time = timeFormat.format(Date())
        )
        current.add(0, newItem)
        if (current.size > 50) {
            current.removeAt(current.size - 1)
        }
        persist(context, current)
        return current
    }

    fun deleteItem(context: Context, id: Long): List<HistoryItem> {
        val current = load(context).toMutableList()
        current.removeAll { it.id == id }
        persist(context, current)
        return current
    }

    fun clearAll(context: Context): List<HistoryItem> {
        persist(context, emptyList())
        return emptyList()
    }

    private fun persist(context: Context, list: List<HistoryItem>) {
        val sp = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val arr = JSONArray()
        for (item in list) {
            val obj = JSONObject().apply {
                put("id", item.id)
                put("formula", item.formula)
                put("result", item.result)
                put("time", item.time)
            }
            arr.put(obj)
        }
        sp.edit().putString(KEY_HISTORY, arr.toString()).apply()
    }
}

class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private var speechRecognizer: SpeechRecognizer? = null

    // 상태 관리용 State
    private var transcriptState = mutableStateOf("마이크를 누르고 말하세요")
    private var formulaState = mutableStateOf("")
    private var resultState = mutableStateOf("0")
    private var isListeningState = mutableStateOf(false)
    private var historyState = mutableStateOf<List<HistoryItem>>(emptyList())
    private var showHistoryState = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)

        // 저장된 계산 기록 불러오기
        historyState.value = HistoryManager.load(this)

        // 마이크 권한 요청
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 101)
        }

        // 구글 팝업 없는 인앱 음성 인식기 초기화
        initSpeechRecognizer()

        setContent {
            if (showHistoryState.value) {
                HistoryScreen(
                    historyList = historyState.value,
                    onBack = { showHistoryState.value = false },
                    onDeleteItem = { id ->
                        historyState.value = HistoryManager.deleteItem(this@MainActivity, id)
                    },
                    onClearAll = {
                        historyState.value = HistoryManager.clearAll(this@MainActivity)
                    }
                )
            } else {
                VoiceCalculatorApp(
                    transcript = transcriptState.value,
                    formula = formulaState.value,
                    resultText = resultState.value,
                    isListening = isListeningState.value,
                    historyCount = historyState.value.size,
                    onMicClick = { toggleListening() },
                    onHistoryClick = { showHistoryState.value = true }
                )
            }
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

                            // 유효한 계산 결과는 히스토리에 자동 저장
                            if (r.isNotEmpty() && r != "계산 불가" && r != "다시 말씀해 주세요") {
                                historyState.value = HistoryManager.saveItem(this@MainActivity, f, r)
                            }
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
    historyCount: Int,
    onMicClick: () -> Unit,
    onHistoryClick: () -> Unit
) {
    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0B0F19))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = transcript,
                color = if (isListening) Color(0xFFEF4444) else Color(0xFF94A3B8),
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
                maxLines = 2,
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp)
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
                    fontSize = if (resultText.length > 8) 18.sp else 26.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
            }

            // 하단 버튼 영역: 마이크 버튼 & 계산 기록(📋) 버튼
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 원형 마이크 버튼 (그라데이션 + 외곽 링 + 벡터 마이크 아이콘)
                val micGradient = if (isListening) {
                    Brush.linearGradient(
                        colors = listOf(Color(0xFFF87171), Color(0xFFDC2626), Color(0xFF991B1B))
                    )
                } else {
                    Brush.linearGradient(
                        colors = listOf(Color(0xFF60A5FA), Color(0xFF2563EB), Color(0xFF1E40AF))
                    )
                }
                val ringColor = if (isListening) Color(0x66FCA5A5) else Color(0x5593C5FD)

                Box(
                    modifier = Modifier
                        .size(58.dp)
                        .clip(CircleShape)
                        .background(ringColor)
                        .padding(4.dp)
                        .clip(CircleShape)
                        .background(micGradient)
                        .border(1.dp, Color(0x44FFFFFF), CircleShape)
                        .clickable { onMicClick() },
                    contentAlignment = Alignment.Center
                ) {
                    PrettyMicIcon(
                        isListening = isListening,
                        modifier = Modifier.size(26.dp)
                    )
                }

                Spacer(modifier = Modifier.width(14.dp))

                // 계산 기록 버튼 (저장된 개수 표시)
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF334155))
                        .clickable { onHistoryClick() },
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(text = "📋", fontSize = 13.sp)
                        Text(
                            text = "$historyCount",
                            color = Color(0xFF93C5FD),
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PrettyMicIcon(
    isListening: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val strokeWidth = w * 0.085f

        // 1. 마이크 캡슐 헤드 (둥근 알약 모양)
        val headWidth = w * 0.36f
        val headHeight = h * 0.52f
        val headLeft = (w - headWidth) / 2f
        val headTop = h * 0.08f

        drawRoundRect(
            color = Color.White,
            topLeft = Offset(headLeft, headTop),
            size = Size(headWidth, headHeight),
            cornerRadius = CornerRadius(headWidth / 2f, headWidth / 2f)
        )

        // 캡슐 내부 상단 은은한 포인트 라인 (스튜디오 마이크 디테일)
        val lineColor = if (isListening) Color(0xFFDC2626) else Color(0xFF2563EB)
        drawLine(
            color = lineColor,
            start = Offset(w * 0.43f, h * 0.25f),
            end = Offset(w * 0.57f, h * 0.25f),
            strokeWidth = strokeWidth * 0.65f,
            cap = StrokeCap.Round
        )
        drawLine(
            color = lineColor,
            start = Offset(w * 0.43f, h * 0.37f),
            end = Offset(w * 0.57f, h * 0.37f),
            strokeWidth = strokeWidth * 0.65f,
            cap = StrokeCap.Round
        )

        // 2. U자형 마이크 거치대 아크
        val arcWidth = w * 0.62f
        val arcHeight = h * 0.46f
        val arcLeft = (w - arcWidth) / 2f
        val arcTop = h * 0.26f

        drawArc(
            color = Color.White,
            startAngle = 0f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(arcLeft, arcTop),
            size = Size(arcWidth, arcHeight),
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
        )

        // 3. 하단 스탠드 기둥 및 받침대
        val stemTop = arcTop + arcHeight
        val stemBottom = h * 0.90f
        drawLine(
            color = Color.White,
            start = Offset(w / 2f, stemTop),
            end = Offset(w / 2f, stemBottom),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round
        )
        drawLine(
            color = Color.White,
            start = Offset(w * 0.34f, stemBottom),
            end = Offset(w * 0.66f, stemBottom),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round
        )
    }
}

// 계산 기록 관리 화면
@Composable
fun HistoryScreen(
    historyList: List<HistoryItem>,
    onBack: () -> Unit,
    onDeleteItem: (Long) -> Unit,
    onClearAll: () -> Unit
) {
    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0B0F19))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 상단 바: 뒤로가기 / 제목 / 전체 삭제
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 뒤로가기 버튼
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF334155))
                        .clickable { onBack() },
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = "◀", color = Color.White, fontSize = 11.sp)
                }

                Text(
                    text = "기록 (${historyList.size})",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )

                // 전체 삭제 버튼
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(if (historyList.isNotEmpty()) Color(0xFF7F1D1D) else Color(0xFF1E293B))
                        .clickable { if (historyList.isNotEmpty()) onClearAll() },
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = "🗑️", fontSize = 12.sp)
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            if (historyList.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "저장된 기록이 없습니다",
                        color = Color(0xFF64748B),
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    items(historyList, key = { it.id }) { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF1E293B))
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f)
                            ) {
                                if (item.formula.isNotEmpty()) {
                                    Text(
                                        text = item.formula,
                                        color = Color(0xFF94A3B8),
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = item.result,
                                    color = Color(0xFF60A5FA),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = item.time,
                                    color = Color(0xFF475569),
                                    fontSize = 8.sp
                                )
                            }

                            // 개별 삭제 버튼
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF334155))
                                    .clickable { onDeleteItem(item.id) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(text = "✕", color = Color(0xFFF87171), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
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
