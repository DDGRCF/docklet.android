package dev.ddgrcf.docklet.ui

import dev.ddgrcf.docklet.motion.CompanionBody

internal fun supportsGrip(id: String) = CompanionBody.find(id)?.supportsGrip == true

internal fun floats(id: String) = CompanionBody.find(id)?.floats == true

internal fun bodyAction(id: String, action: String) = CompanionBody.find(id)?.action(action) ?: action
