package app.template.patches.eyecon.ui

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.methodCall

// The main screen method that shows or hides the AI chat button: it reads View.isFocused and then
// calls View.setVisibility (the class name is kept by R8, the method name is not).
internal object AiButtonFingerprint : Fingerprint(
    definingClass = "Lcom/eyecon/global/MainScreen/MainFragment;",
    returnType = "V",
    parameters = listOf(),
    filters = listOf(
        methodCall(definingClass = "Landroid/view/View;", name = "isFocused"),
        methodCall(definingClass = "Landroid/view/View;", name = "setVisibility"),
    ),
)
