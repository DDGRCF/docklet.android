package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.motion.CompanionBody

internal fun supportsGrip(id: String) = CompanionBody.find(id)?.supportsGrip == true

internal fun floats(id: String) = CompanionBody.find(id)?.floats == true

internal fun bodyAction(id: String, action: String) = CompanionBody.find(id)?.action(action) ?: action
