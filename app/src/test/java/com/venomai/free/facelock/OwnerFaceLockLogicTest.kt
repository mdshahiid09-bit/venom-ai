package com.venomai.free.facelock

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnerFaceLockLogicTest {

    @Test
    fun ownerFaceProfile_isCompleteRequiresAllFivePoses() {
        val partial = OwnerFaceProfile(
            poses = listOf(
                FacePoseTemplate(FacePoseStep.CENTER, listOf(1f), List(144) { 0f }),
                FacePoseTemplate(FacePoseStep.LEFT, listOf(1f), List(144) { 0f })
            )
        )
        assertFalse(partial.isComplete())

        val full = OwnerFaceProfile(
            poses = FacePoseStep.entries.map { pose ->
                FacePoseTemplate(pose, listOf(1f), List(144) { 0.1f })
            }
        )
        assertTrue(full.isComplete())
    }

    @Test
    fun isLegacyProfile_detectsMismatchedAppearanceVectorDimensions() {
        val empty = OwnerFaceProfile(poses = emptyList())
        assertFalse(OwnerFaceDescriptorExtractor.isLegacyProfile(empty))

        val legacy = OwnerFaceProfile(
            poses = listOf(FacePoseTemplate(FacePoseStep.CENTER, listOf(1f), List(64) { 0f }))
        )
        assertTrue(OwnerFaceDescriptorExtractor.isLegacyProfile(legacy))

        val modern = OwnerFaceProfile(
            poses = listOf(FacePoseTemplate(FacePoseStep.CENTER, listOf(1f), List(144) { 0f }))
        )
        assertFalse(OwnerFaceDescriptorExtractor.isLegacyProfile(modern))
    }
}
