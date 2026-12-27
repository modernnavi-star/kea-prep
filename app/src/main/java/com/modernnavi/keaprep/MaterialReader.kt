package com.modernnavi.keaprep

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal sealed interface MaterialBlock {
    data class Subtitle(val text: String) : MaterialBlock
    data class SectionHeader(val index: Int, val marker: String, val title: String, val kind: SectionKind) : MaterialBlock
    data class Bullet(val label: String?, val body: String, val isExamTip: Boolean) : MaterialBlock
    data class FlashChain(val items: List<String>) : MaterialBlock
    data class RapidQa(val number: String, val question: String, val answer: String) : MaterialBlock
    data class MathsProblem(val header: String, val number: String, val question: String, val steps: List<Pair<String, String>>, val answer: String) : MaterialBlock
    data class DiagramNote(val label: String) : MaterialBlock
    data class Paragraph(val text: String) : MaterialBlock
}

internal enum class SectionKind {
    NORMAL,
    KARNATAKA,
    FLASH_CHAIN,
    EXAM_TRAP,
}

private val headingMarkers = setOf(
    '✦', '★', '◆', '◉', '▸', '▣', '✎', '❧', '♛', '❖', '⚛', '⚡', '◈', '⬢',
    '✿', '✠', '§', '✒', '☸', '≈', '✔', '●', '▲', 'π',
)

private val dividerRegex = Regex("^[=\\-─━_]{4,}$")
private val rapidQuestionRegex = Regex("^(\\d+)\\.\\s+(.+)$")
private val mathsHeaderRegex = Regex("^ಲೆಕ್ಕ\\s+(\\d+)\\.\\s*(.*)$")
private val mathsStepRegex = Regex("^([1-9])([^\\d\\s].*)$")
private val mathsStepNumRegex = Regex("^([1-9])(\\d.*|[\\(₹×÷=+].*)$")

internal fun parseMaterialBlocks(content: String, isRapidRevision: Boolean, isSolvedMaths: Boolean): List<MaterialBlock> {
    val lines = content.lines().map { it.trim() }
    val result = mutableListOf<MaterialBlock>()
    var sectionIndex = 0
    var i = 0
    var sawFirstContent = false

    while (i < lines.size) {
        val line = lines[i]
        if (line.isBlank() || dividerRegex.matches(line)) {
            i++
            continue
        }

        // Solved maths problem block: "ಲೆಕ್ಕ N. question" -> steps -> final answer
        if (isSolvedMaths) {
            val mathMatch = mathsHeaderRegex.matchEntire(line)
            if (mathMatch != null) {
                sawFirstContent = true
                val number = mathMatch.groupValues[1]
                val question = mathMatch.groupValues[2].trim()
                val collected = mutableListOf<String>()
                i++
                while (i < lines.size) {
                    val next = lines[i]
                    if (next.isBlank()) {
                        i++
                        continue
                    }
                    if (mathsHeaderRegex.matches(next) || (next.firstOrNull() in headingMarkers && !next.startsWith("1"))) break
                    if (dividerRegex.matches(next)) {
                        i++
                        continue
                    }
                    collected.add(next)
                    i++
                }
                val steps = mutableListOf<Pair<String, String>>()
                var answer = ""
                if (collected.isNotEmpty()) {
                    // Last line without a leading step marker is typically the final answer.
                    val lastLine = collected.last()
                    val bodyLines = if (collected.size >= 2) {
                        answer = lastLine
                        collected.dropLast(1)
                    } else {
                        collected
                    }
                    var expectedStep = 1
                    for (entry in bodyLines) {
                        val stepMatch = mathsStepRegex.matchEntire(entry) ?: mathsStepNumRegex.matchEntire(entry)
                        if (stepMatch != null && stepMatch.groupValues[1].toInt() == expectedStep) {
                            steps.add(stepMatch.groupValues[1] to stepMatch.groupValues[2].trim())
                            expectedStep++
                        } else {
                            steps.add(expectedStep.toString() to entry)
                            expectedStep++
                        }
                    }
                }
                result.add(MaterialBlock.MathsProblem(line, number, question, steps, answer))
                continue
            }
        }

        // Rapid revision Q&A pair: "N. question" followed by "➤ answer"
        if (isRapidRevision || line.startsWith("➤")) {
            val qMatch = rapidQuestionRegex.matchEntire(line)
            if (qMatch != null) {
                var j = i + 1
                while (j < lines.size && lines[j].isBlank()) j++
                if (j < lines.size && lines[j].startsWith("➤")) {
                    sawFirstContent = true
                    val answer = lines[j].removePrefix("➤").trim()
                    result.add(MaterialBlock.RapidQa(qMatch.groupValues[1], qMatch.groupValues[2].trim(), answer))
                    i = j + 1
                    continue
                }
            }
        }

        // Section headings using master-book symbols
        val firstChar = line.first()
        if (firstChar in headingMarkers && line.length < 140) {
            sawFirstContent = true
            val title = line.substring(1).trim().ifBlank { line }
            val kind = when {
                firstChar == '★' || title.contains("ಕರ್ನಾಟಕ ಸಂಪರ್ಕ") -> SectionKind.KARNATAKA
                title.contains("ಫ್ಲ್ಯಾಷ್ ಸರಪಳಿ") || title.contains("Flash", ignoreCase = true) -> SectionKind.FLASH_CHAIN
                firstChar == '⚡' || title.contains("ಗೊಂದಲ ಜೋಡಿ") -> SectionKind.EXAM_TRAP
                else -> SectionKind.NORMAL
            }
            result.add(MaterialBlock.SectionHeader(sectionIndex++, firstChar.toString(), title, kind))
            i++
            continue
        }

        // Short opening subtitle before first heading (e.g. date range or section tag)
        if (!sawFirstContent && line.length <= 90 && !line.startsWith("•") && !line.contains("◆")) {
            sawFirstContent = true
            result.add(MaterialBlock.Subtitle(line))
            i++
            continue
        }

        sawFirstContent = true

        // Bullet items: split into bold lead-in term + body when formatted as "Term: Details"
        if (line.startsWith("•")) {
            val raw = line.removePrefix("•").trim()
            val colonIdx = raw.indexOf(':')
            val hasLabel = colonIdx in 1..72 && colonIdx < raw.lastIndex
            val label = if (hasLabel) raw.substring(0, colonIdx).trim() else null
            val body = if (hasLabel) raw.substring(colonIdx + 1).trim() else raw
            val isTip = raw.startsWith("ಪರೀಕ್ಷಾ ಟಿಪ್") ||
                raw.startsWith("Exam Tip", ignoreCase = true) ||
                (label != null && (label.contains("ಪರೀಕ್ಷಾ ಟಿಪ್") || label.contains("Exam Tip", ignoreCase = true)))
            result.add(MaterialBlock.Bullet(label, body, isTip))
            i++
            continue
        }

        // Flash chain line separated by '◆'
        if (line.contains("◆") && !line.startsWith("◆")) {
            val parts = line.split("◆").map { it.trim() }.filter { it.isNotBlank() }
            if (parts.size >= 2) {
                result.add(MaterialBlock.FlashChain(parts))
                i++
                continue
            }
        }

        // Diagram placeholder note
        if (line.startsWith("[") && line.endsWith("]") && line.length <= 80) {
            result.add(MaterialBlock.DiagramNote(line.removePrefix("[").removeSuffix("]").trim()))
            i++
            continue
        }

        // Arrow answer stand-alone (outside rapid Q&A)
        if (line.startsWith("➤")) {
            result.add(MaterialBlock.Bullet(null, line.removePrefix("➤").trim(), isExamTip = false))
            i++
            continue
        }

        // All-caps short English heading
        if (line.length in 3..68 && line.any { it in 'A'..'Z' } && line == line.uppercase() && !line.contains(". ")) {
            result.add(MaterialBlock.SectionHeader(sectionIndex++, "§", line, SectionKind.NORMAL))
            i++
            continue
        }

        result.add(MaterialBlock.Paragraph(line))
        i++
    }

    return result
}

internal fun extractSectionHeaders(blocks: List<MaterialBlock>): List<MaterialBlock.SectionHeader> =
    blocks.filterIsInstance<MaterialBlock.SectionHeader>()

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StructuredMaterialBody(
    blocks: List<MaterialBlock>,
    fontScale: Float,
    topicId: String,
    onSectionPositioned: (Int, Float) -> Unit,
) {
    val hasRapidQa = remember(blocks) { blocks.any { it is MaterialBlock.RapidQa } }
    var revealAllAnswers by remember(topicId) { mutableStateOf(false) }
    val revealedMap = remember(topicId) { mutableStateMapOf<String, Boolean>() }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (hasRapidQa) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (revealAllAnswers) "All answers visible" else "Tap any question to reveal answer",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.weight(1f),
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.clickable {
                            revealAllAnswers = !revealAllAnswers
                            revealedMap.clear()
                        },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (revealAllAnswers) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = if (revealAllAnswers) "Hide all" else "Show all",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }

        SelectionContainer {
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                blocks.forEach { block ->
                    when (block) {
                        is MaterialBlock.Subtitle -> {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Text(
                                    text = block.text,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    fontSize = (12f * fontScale).sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }

                        is MaterialBlock.SectionHeader -> {
                            val badgeBg = when (block.kind) {
                                SectionKind.KARNATAKA -> MaterialTheme.colorScheme.tertiaryContainer
                                SectionKind.FLASH_CHAIN -> MaterialTheme.colorScheme.secondaryContainer
                                SectionKind.EXAM_TRAP -> MaterialTheme.colorScheme.errorContainer
                                SectionKind.NORMAL -> MaterialTheme.colorScheme.primaryContainer
                            }
                            val badgeFg = when (block.kind) {
                                SectionKind.KARNATAKA -> MaterialTheme.colorScheme.onTertiaryContainer
                                SectionKind.FLASH_CHAIN -> MaterialTheme.colorScheme.onSecondaryContainer
                                SectionKind.EXAM_TRAP -> MaterialTheme.colorScheme.onErrorContainer
                                SectionKind.NORMAL -> MaterialTheme.colorScheme.onPrimaryContainer
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = if (block.index == 0) 4.dp else 12.dp)
                                    .onGloballyPositioned { coords ->
                                        onSectionPositioned(block.index, coords.positionInParent().y)
                                    },
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(badgeBg),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = block.marker,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = badgeFg,
                                        )
                                    }
                                    Text(
                                        text = block.title,
                                        fontSize = (16.5f * fontScale).sp,
                                        fontWeight = FontWeight.Bold,
                                        lineHeight = (22f * fontScale).sp,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                            }
                        }

                        is MaterialBlock.Bullet -> {
                            if (block.isExamTip) {
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.85f)),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f)),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        horizontalArrangement = Arrangement.spacedBy(9.dp),
                                        verticalAlignment = Alignment.Top,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Lightbulb,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                            modifier = Modifier.padding(top = 2.dp).size(18.dp),
                                        )
                                        Text(
                                            text = buildAnnotatedString {
                                                if (block.label != null) {
                                                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                                                        append(block.label)
                                                        append(": ")
                                                    }
                                                }
                                                append(block.body)
                                            },
                                            fontSize = (14f * fontScale).sp,
                                            lineHeight = (21f * fontScale).sp,
                                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                                        )
                                    }
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(start = 2.dp, end = 2.dp),
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .padding(top = (8f * fontScale).dp)
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary),
                                    )
                                    Text(
                                        text = buildAnnotatedString {
                                            if (block.label != null) {
                                                withStyle(
                                                    SpanStyle(
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                    ),
                                                ) {
                                                    append(block.label)
                                                    append(": ")
                                                }
                                            }
                                            append(block.body)
                                        },
                                        fontSize = (14.8f * fontScale).sp,
                                        lineHeight = (23f * fontScale).sp,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.92f),
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }

                        is MaterialBlock.FlashChain -> {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                FlowRow(
                                    modifier = Modifier.padding(11.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    block.items.forEachIndexed { idx, item ->
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Surface(
                                                color = MaterialTheme.colorScheme.surface,
                                                shape = RoundedCornerShape(8.dp),
                                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                            ) {
                                                Text(
                                                    text = item,
                                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                                    fontSize = (12.5f * fontScale).sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                )
                                            }
                                            if (idx < block.items.lastIndex) {
                                                Text(
                                                    text = " →",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        is MaterialBlock.RapidQa -> {
                            val isOpen = revealedMap[block.number] ?: revealAllAnswers
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { revealedMap[block.number] = !isOpen },
                                border = BorderStroke(1.dp, if (isOpen) MaterialTheme.colorScheme.primary.copy(alpha = 0.4f) else MaterialTheme.colorScheme.outlineVariant),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(7.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.spacedBy(9.dp),
                                    ) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                            shape = RoundedCornerShape(6.dp),
                                        ) {
                                            Text(
                                                text = block.number,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            )
                                        }
                                        Text(
                                            text = block.question,
                                            fontSize = (14.5f * fontScale).sp,
                                            fontWeight = FontWeight.SemiBold,
                                            lineHeight = (21f * fontScale).sp,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    AnimatedVisibility(visible = isOpen) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Text(
                                                text = "➤ ${block.answer}",
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                                fontSize = (14f * fontScale).sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            )
                                        }
                                    }
                                    if (!isOpen) {
                                        Text(
                                            text = "Tap to reveal answer",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(start = 34.dp),
                                        )
                                    }
                                }
                            }
                        }

                        is MaterialBlock.MathsProblem -> {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Column(
                                    modifier = Modifier.padding(13.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.primary,
                                            shape = RoundedCornerShape(7.dp),
                                        ) {
                                            Text(
                                                text = "Q${block.number}",
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onPrimary,
                                            )
                                        }
                                        Text(
                                            text = block.question,
                                            fontSize = (14.5f * fontScale).sp,
                                            fontWeight = FontWeight.Bold,
                                            lineHeight = (21f * fontScale).sp,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    if (block.steps.isNotEmpty()) {
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                                        block.steps.forEach { (stepNo, stepText) ->
                                            Row(
                                                verticalAlignment = Alignment.Top,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .padding(top = 1.dp)
                                                        .size(20.dp)
                                                        .clip(CircleShape)
                                                        .background(MaterialTheme.colorScheme.surfaceVariant),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Text(
                                                        text = stepNo,
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                                Text(
                                                    text = stepText,
                                                    fontSize = (13.8f * fontScale).sp,
                                                    lineHeight = (20f * fontScale).sp,
                                                    modifier = Modifier.weight(1f),
                                                )
                                            }
                                        }
                                    }
                                    if (block.answer.isNotBlank()) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                Text(
                                                    text = "ANS",
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                )
                                                Text(
                                                    text = block.answer,
                                                    fontSize = (14.5f * fontScale).sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        is MaterialBlock.DiagramNote -> {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.AutoAwesome,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = block.label,
                                        fontSize = (12f * fontScale).sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }

                        is MaterialBlock.Paragraph -> {
                            Text(
                                text = block.text,
                                fontSize = (14.8f * fontScale).sp,
                                lineHeight = (23f * fontScale).sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.92f),
                            )
                        }
                    }
                }
            }
        }
    }
}
