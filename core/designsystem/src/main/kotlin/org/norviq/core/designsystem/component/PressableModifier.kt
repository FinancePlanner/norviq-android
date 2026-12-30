package org.norviq.core.designsystem.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.norviq.core.designsystem.theme.MotionTokens

private const val PRESSED_SCALE = 0.97f
private const val PRESSED_ALPHA = 0.9f

/**
 * What is pressed gets a little smaller and fainter, as on iOS. Where animations are switched off on the phone, it only
 * gets fainter. [interactionSource] is the one of the button or the clickable.
 */
fun Modifier.pressable(interactionSource: InteractionSource): Modifier = this then PressableElement(interactionSource)

private data class PressableElement(val source: InteractionSource) : ModifierNodeElement<PressableNode>() {
    override fun create() = PressableNode(source)

    override fun update(node: PressableNode) = node.follow(source)
}

private class PressableNode(private var source: InteractionSource) :
    Modifier.Node(),
    LayoutModifierNode {
    /** From 0, at rest, to 1, pressed. */
    private val pressed = Animatable(0f)
    private var watching: Job? = null

    override fun onAttach() = watch()

    fun follow(newSource: InteractionSource) {
        if (newSource == source) return
        source = newSource
        watching?.cancel()
        watch()
    }

    private fun watch() {
        watching = coroutineScope.launch {
            // Those of the source that is watched now. Also after the node was taken off and used again.
            val down = mutableSetOf<PressInteraction.Press>()
            pressed.snapTo(0f)
            source.interactions.collect {
                when (it) {
                    is PressInteraction.Press -> down.add(it)
                    is PressInteraction.Release -> down.remove(it.press)
                    is PressInteraction.Cancel -> down.remove(it.press)
                    else -> return@collect
                }
                launch {
                    pressed.animateTo(
                        if (down.isEmpty()) 0f else 1f,
                        tween(MotionTokens.FAST_MILLIS, easing = MotionTokens.decelerate)
                    )
                }
            }
        }
    }

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            placeable.placeWithLayer(0, 0) {
                val still = coroutineScope.coroutineContext[MotionDurationScale]?.scaleFactor == 0f
                val scale = if (still) 1f else lerp(1f, PRESSED_SCALE, pressed.value)
                scaleX = scale
                scaleY = scale
                alpha = lerp(1f, PRESSED_ALPHA, pressed.value)
            }
        }
    }
}
