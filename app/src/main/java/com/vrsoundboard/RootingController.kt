package com.vrsoundboard

import android.content.Context
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * On-device wireless ADB controller for the Quest's localhost Wireless Debugging service.
 * The root payload is injected at build time from the user-provided ReLapse APK after
 * independent SHA-256 checks. No ReLapse UI or anti-root scripts are packaged.
 */
class RootingController(
    private val context: Context,
    private val onOutput: (String) -> Unit = {}
) {
    data class CommandResult(val exitCode: Int, val output: String) {
        val success: Boolean get() = exitCode == 0
    }

    private val adbFile = File(context.applicationInfo.nativeLibraryDir, "libadb.so")
    private val adbHome = File(context.filesDir, "adb-home")
    private val adbAndroidHome = File(adbHome, ".android")

    private fun ensureAdb(): File {
        if (!adbFile.isFile) {
            throw IllegalStateException("The bundled ADB executable is missing. Reinstall the latest SoundDeck APK.")
        }
        adbHome.mkdirs()
        adbAndroidHome.mkdirs()
        if (!adbFile.canExecute() && !adbFile.setExecutable(true)) {
            throw IllegalStateException("Android would not allow the bundled ADB executable to run.")
        }
        return adbFile
    }

    private fun runAdb(args: List<String>, timeoutSeconds: Long = 60): CommandResult {
        val executable = ensureAdb()
        val command = ArrayList<String>(args.size + 1)
        command.add(executable.absolutePath)
        command.addAll(args)

        val builder = ProcessBuilder(command).redirectErrorStream(true)
        builder.environment()["HOME"] = adbHome.absolutePath
        builder.environment()["ANDROID_USER_HOME"] = adbAndroidHome.absolutePath
        builder.environment()["ADB_VENDOR_KEYS"] = File(adbAndroidHome, "adbkey").absolutePath

        val process = builder.start()
        val output = StringBuilder()
        val reader = Thread {
            process.inputStream.bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    synchronized(output) {
                        output.append(line).append('\n')
                    }
                    try { onOutput(line) } catch (_: Exception) { }
                }
            }
        }.apply { isDaemon = true; start() }

        val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
        if (!finished) {
            process.destroy()
            if (!process.waitFor(3, TimeUnit.SECONDS)) process.destroyForcibly()
            reader.join(3000)
            throw IllegalStateException("ADB command timed out after $timeoutSeconds seconds.")
        }
        reader.join(5000)
        val text = synchronized(output) { output.toString().trim() }
        return CommandResult(process.exitValue(), text)
    }

    fun pair(pairingPort: String, pairingCode: String): String {
        requirePort(pairingPort)
        require(pairingCode.matches(Regex("\\d{6}"))) {
            "Enter the six-digit Wireless Debugging pairing code shown by Quest."
        }
        val result = runAdb(listOf("pair", "localhost:$pairingPort", pairingCode))
        if (!result.success || !result.output.contains("paired", ignoreCase = true)) {
            throw IllegalStateException("ADB pairing failed. ${result.output.ifBlank { "No response from ADB." }}")
        }
        return result.output
    }

    fun connect(connectionPort: String): String {
        requirePort(connectionPort)
        val result = runAdb(listOf("connect", "localhost:$connectionPort"))
        val connected = result.success && (
            result.output.contains("connected to", ignoreCase = true) ||
            result.output.contains("already connected", ignoreCase = true)
        )
        if (!connected) {
            throw IllegalStateException("ADB connection failed. ${result.output.ifBlank { "No response from ADB." }}")
        }
        return result.output
    }

    fun checkDevice(connectionPort: String): String {
        requirePort(connectionPort)
        val serial = "localhost:$connectionPort"
        val device = shell(serial, "getprop", "ro.product.device")
        val build = shell(serial, "getprop", "ro.build.version.incremental")
        val kernel = shell(serial, "uname", "-r")
        return "Device: ${device.output.trim()}\nBuild: ${build.output.trim()}\nKernel: ${kernel.output.trim()}"
    }

    fun checkRoot(connectionPort: String): String {
        requirePort(connectionPort)
        val result = shell("localhost:$connectionPort", "su", "-c", "id -u")
        if (result.success && result.output.lines().lastOrNull()?.trim() == "0") {
            return "ROOT VERIFIED: UID 0. Root is available for this boot."
        }
        return "ROOT NOT VERIFIED. ${result.output.ifBlank { "The su command did not return UID 0." }}"
    }

    /**
     * Ends the current temporary root session by rebooting the headset.
     * This intentionally does not try to delete files or reverse unknown system changes.
     */
    fun removeRootByReboot(connectionPort: String): String {
        requirePort(connectionPort)
        val serial = "localhost:$connectionPort"
        val currentStatus = checkRoot(connectionPort)
        if (!currentStatus.startsWith("ROOT VERIFIED")) {
            return "$currentStatus\nNo reboot was sent because an active root session was not verified."
        }

        val reboot = runAdb(listOf("-s", serial, "reboot"), 30)
        if (!reboot.success) {
            throw IllegalStateException(
                "ADB could not confirm the reboot command. If the Quest has already started restarting, wait for it to start and reconnect ADB. ${reboot.output}"
            )
        }
        return "REMOVE ROOT REQUESTED\nThe Quest is restarting. The temporary root session for this boot should end when it starts again.\nReconnect ADB after startup if you want to check root status."
    }

    fun rootThisBoot(connectionPort: String): String {
        requirePort(connectionPort)
        val serial = "localhost:$connectionPort"

        val device = shell(serial, "getprop", "ro.product.device").output.trim()
        val build = shell(serial, "getprop", "ro.build.version.incremental").output.trim()
        val kernel = shell(serial, "uname", "-r").output.trim()

        if (device != "eureka") {
            throw IllegalStateException("Safety check stopped: expected Quest 3 (eureka), found '$device'. No exploit was run.")
        }
        if (build != "53145330037100520") {
            throw IllegalStateException("Safety check stopped: build '$build' is not the validated Quest 3 build. No exploit was run.")
        }
        if (!kernel.startsWith("5.10.252")) {
            throw IllegalStateException("Safety check stopped: kernel '$kernel' does not match 5.10.252. No exploit was run.")
        }

        val localScript = File(context.cacheDir, "one.sh")
        context.assets.open("root/one.sh").use { input ->
            localScript.outputStream().use { output -> input.copyTo(output) }
        }

        val push = runAdb(listOf("-s", serial, "push", localScript.absolutePath, "/data/local/tmp/one.sh"), 120)
        if (!push.success) {
            throw IllegalStateException("Could not copy the root routine to Quest. ${push.output}")
        }

        val chmod = runAdb(listOf("-s", serial, "shell", "chmod", "755", "/data/local/tmp/one.sh"), 30)
        if (!chmod.success) {
            throw IllegalStateException("Quest would not prepare the root routine. ${chmod.output}")
        }

        onOutput("Firmware checks passed. Starting the one-attempt-per-boot root routine.")
        val run = runAdb(listOf("-s", serial, "shell", "sh", "/data/local/tmp/one.sh"), 960)
        if (!run.success) {
            throw IllegalStateException(
                "Root routine did not report success (exit ${run.exitCode}).\n${run.output.takeLast(6500)}"
            )
        }

        val verify = checkRoot(connectionPort)
        if (!verify.startsWith("ROOT VERIFIED")) {
            throw IllegalStateException("The root routine ended, but root could not be verified.\n${run.output.takeLast(4500)}\n$verify")
        }
        return "ROOTING COMPLETED\n$verify\n\n${run.output.takeLast(4500)}"
    }

    private fun shell(serial: String, vararg command: String): CommandResult {
        return runAdb(listOf("-s", serial, "shell") + command.toList(), 45)
    }

    private fun requirePort(value: String) {
        val port = value.toIntOrNull()
        require(port != null && port in 1..65535) { "Enter a valid Wireless Debugging port (1–65535)." }
    }
}
