package app.template.patches.camscanner.telemetry

import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.returnEarly
import app.template.patches.shared.Constants.COMPATIBILITY_CAMSCANNER

/**
 * LogAgent is CamScanner's own telemetry/log agent. All three Init overloads return 0 (already
 * initialised), so the agent is never created and no event, page view or remote log is sent.
 */
@Suppress("unused")
val disableTelemetryPatch = bytecodePatch(
    name = "Disable telemetry",
    description = "Stops CamScanner's LogAgent telemetry from starting.",
) {
    compatibleWith(COMPATIBILITY_CAMSCANNER)

    execute {
        val logAgent = mutableClassDefBy("Lcom/intsig/logagent/LogAgent;")
        logAgent.methods
            .filter { it.name == "Init" && it.returnType == "I" }
            .forEach { it.returnEarly(0) }
    }
}
