package app.autodownload

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference

private const val EXTENSION = "Lapp/autodownload/AutoDownload;"

private object ApplicationCreate : Fingerprint(
    definingClass = "Lcom/music/bitchord/BitChordApplication;",
    name = "onCreate",
    parameters = emptyList(),
    returnType = "V",
)

private object RecordPlay : Fingerprint(
    definingClass = "Lcom/music/bitchord/data/stats/ListeningStats;",
    name = "record",
    parameters = listOf("Lcom/music/bitchord/data/model/Song;", "J", "Z"),
    returnType = "V",
)

private object DownloadsSettings : Fingerprint(
    name = "invoke",
    custom = { method, classDef ->
        classDef.type.startsWith("Lcom/music/bitchord/ui/screens/SettingsSheetKt") &&
            method.implementation?.instructions?.any {
                ((it as? ReferenceInstruction)?.reference as? StringReference)?.string == "setDownloadLikedSongs"
            } == true
    },
)

@Suppress("unused")
val autoDownloadPatch = bytecodePatch(
    name = "Auto-download after plays",
    description = "Downloads a song once it has been played a set number of times. " +
        "Set the number in Settings > Downloads.",
) {
    compatibleWith(
        Compatibility(
            name = "BitChord",
            packageName = "com.music.bitchord",
            apkFileType = ApkFileType.APK,
            appIconColor = 0xFF8944,
            targets = listOf(AppTarget(version = "1.12", minSdk = 26)),
        ),
    )
    extendWith("extensions/autodownload.mpe")

    execute {
        ApplicationCreate.method.addInstruction(
            0,
            "invoke-static/range { p0 .. p0 }, $EXTENSION->init(Landroid/app/Application;)V",
        )
        // p0 = song, p1-p2 = milliseconds, p3 = counts as a play
        RecordPlay.method.addInstruction(
            0,
            "invoke-static/range { p0 .. p3 }, $EXTENSION->onPlay(Lcom/music/bitchord/data/model/Song;JZ)V",
        )

        val method = DownloadsSettings.method
        val code = method.implementation!!.instructions.toList()
        val marker = code.indexOfFirst {
            ((it as? ReferenceInstruction)?.reference as? StringReference)?.string == "setDownloadLikedSongs"
        }
        val row = (marker until code.size).first {
            val call = (code[it] as? ReferenceInstruction)?.reference as? MethodReference
            call?.definingClass == "Lcom/music/bitchord/ui/screens/SettingsSheetKt;" &&
                call.name.startsWith("Settings")
        }
        // The row's last three arguments are the composer and two ints.
        val call = code[row] as RegisterRangeInstruction
        val composer = call.startRegister + call.registerCount - 3
        method.addInstruction(
            row + 1,
            "invoke-static/range { v$composer .. v$composer }, $EXTENSION->row(Landroidx/compose/runtime/ComposerImpl;)V",
        )
    }
}
