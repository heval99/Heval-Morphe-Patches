package app.template.patches.truecaller.layout

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.template.patches.shared.addInstructionsChecked
import app.template.patches.shared.addInstructionsWithLabelsChecked
import app.template.patches.shared.hevalcontrols.HevalFeature
import app.template.patches.shared.hevalcontrols.featurePatch
import app.template.patches.truecaller.controls.TruecallerControlsCategory
import app.template.patches.truecaller.controls.truecallerControls

private const val BADGES_CLASS = "Lapp/template/extension/truecaller/ProfileBadges;"

// The composable that draws a mark on a profile photo (v4v.a in 26.49.9, an R8 name):
// AvatarBadge(style, size, border, modifier, tag, onClick, composer, changed, default).
internal object AvatarBadgeFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("L", "F", "F", "L", "Ljava/lang/String;", "Lkotlin/jvm/functions/Function0;", "L", "I", "I"),
    strings = listOf("Avatar badge"),
)

// The list item's composable for a small icon after the name (c580.B in 26.49.9):
// NameIcon(shown, drawable, tint, composer, changed, default), which has the semantics tag "badge".
internal object NameBadgeFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("Ljava/lang/Boolean;", "Ljava/lang/Integer;", "L", "L", "I", "I"),
    strings = listOf("badge"),
)

// The call log's own mark after a name (bt20.a in 26.49.9): NameBadge(badge, modifier, composer, changed).
internal object CallLogNameBadgeFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("L", "L", "L", "I"),
    custom = { method, _ -> method.parameterTypes.first().toString().endsWith("/CallLogHistoryItem\$HistoryEntry\$NameBadge;") },
)

@Suppress("unused")
val hideProfileBadgesPatch = truecallerControls.featurePatch(
    // ProfileBadges.FEATURE must match the id.
    HevalFeature(
        id = "truecaller.hide_profile_badges",
        name = "Hide profile badges",
        description = "Hides the Truecaller, Premium, Gold and \"true\" marks on photos and names. Verified business marks stay.",
        category = TruecallerControlsCategory.TABS,
        restartRequired = true,
        default = false,
    ),
) {
    classDefBy(BADGES_CLASS)

    // The style's only int is its drawable.
    val style = AvatarBadgeFingerprint.method.parameterTypes.first().toString()
    val icon = classDefBy(style).instanceFields.singleOrNull { it.type == "I" }
        ?: throw PatchException("The avatar badge style $style does not have exactly one int field")
    // Returning before the composable starts its group is a skipped call for its caller.
    AvatarBadgeFingerprint.method.addInstructionsWithLabelsChecked(
        0,
        """
            move-object/from16 v0, p0
            iget v0, v0, $style->${icon.name}:I
            invoke-static { v0 }, $BADGES_CLASS->isHidden(I)Z
            move-result v0
            if-eqz v0, :heval_shown
            return-void
            :heval_shown
            nop
        """,
    )

    NameBadgeFingerprint.method.addInstructionsChecked(
        0,
        """
            invoke-static/range { p1 .. p2 }, $BADGES_CLASS->show(Ljava/lang/Boolean;Ljava/lang/Integer;)Ljava/lang/Boolean;
            move-result-object p1
        """,
    )

    CallLogNameBadgeFingerprint.method.addInstructionsWithLabelsChecked(
        0,
        """
            invoke-static/range { p0 .. p0 }, $BADGES_CLASS->isHidden(Ljava/lang/Enum;)Z
            move-result v0
            if-eqz v0, :heval_shown
            return-void
            :heval_shown
            nop
        """,
    )
}
