package dev.omalauncher.craka

internal fun companionPose(
    speaking: Boolean = false,
    listening: Boolean = false,
    thinking: Boolean = false,
    working: Boolean = false,
    failed: Boolean = false,
    interaction: CharacterPose? = null,
    sleeping: Boolean = false,
): CharacterPose = when {
    speaking -> CharacterPose.Speak
    listening -> CharacterPose.Listen
    working -> CharacterPose.Write
    thinking -> CharacterPose.Think
    failed -> CharacterPose.Error
    interaction != null -> interaction
    sleeping -> CharacterPose.Sleep
    else -> CharacterPose.Idle
}
