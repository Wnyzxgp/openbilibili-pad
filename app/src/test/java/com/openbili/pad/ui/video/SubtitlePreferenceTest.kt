package com.openbili.pad.ui.video

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** R9-01：用户字幕偏好跨分 P 保留，过渡态只清内容。 */
class SubtitlePreferenceTest {

    @Test
    fun enabledButNoCuesDoesNotShow() {
        assertFalse(effectiveSubtitleOn(enabled = true, cueCount = 0))
    }

    @Test
    fun enabledWithCuesShows() {
        assertTrue(effectiveSubtitleOn(enabled = true, cueCount = 3))
    }

    @Test
    fun disabledWithCuesDoesNotShow() {
        assertFalse(effectiveSubtitleOn(enabled = false, cueCount = 3))
    }

    @Test
    fun overlapTransitionKeepsPreferenceAndShowsNewCues() {
        // P1 开启字幕 → 切 P2 过渡态清空 cues（但偏好仍为 true）→ P3 成功且有字幕
        val preference = true
        assertFalse(effectiveSubtitleOn(preference, cueCount = 0))
        assertTrue(effectiveSubtitleOn(preference, cueCount = 2))
    }

    @Test
    fun overlapTransitionKeepsOffPreference() {
        // 用户原本关闭字幕：即使新分 P 有字幕也不自动打开
        val preference = false
        assertFalse(effectiveSubtitleOn(preference, cueCount = 2))
    }
}
