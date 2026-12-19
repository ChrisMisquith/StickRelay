package dev.tiltcontroller

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LayoutEditorTest {
    @Test
    fun onlyTheDraggingControlCanMoveOrFinishItsGesture() {
        val start = ControlPosition(.2f, .5f).sized(1.5f, .75f)
        val draft = mutableStateOf<ControlLayout>(mapOf(Control.A to start))
        val change = mutableStateOf<(ControlLayout) -> Unit>({ draft.value = it })
        val viewport = mapOf(Control.A to ControlSize(80f, 80f, 800f, 400f))
        val editor = LayoutEditorState(draft, change, viewport)

        editor.startMove(Control.A)
        val original = editor.drag
        editor.move(Offset(100f, 0f), Control.B)
        editor.endMove()
        assertEquals(original, editor.drag)

        editor.move(Offset(68f, 0f), Control.A)
        editor.endMove(Control.A)
        val moved = requireNotNull(draft.value[Control.A])
        assertEquals(.3f, moved.x, .001f)
        assertEquals(start.widthScale, moved.widthScale, .001f)
        assertEquals(start.heightScale, moved.heightScale, .001f)
        assertNull(editor.drag)

        editor.remove(Control.A)
        assertEquals(emptyMap<Control, ControlPosition?>(), draft.value)
        assertNull(editor.selected)
    }

    @Test
    fun paletteFitsNarrowLandscapeScreens() {
        assertEquals(240f, editorScale(500.dp, 320.dp).menuWidth.value, .001f)
    }
}
