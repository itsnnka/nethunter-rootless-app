package moe.nnka.nethunter

class DynamicLoader {

    companion object {
        init {
            System.loadLibrary("nethunter")
        }
    }

    var logListener: ((String) -> Unit)? = null

    @Suppress("unused")
    fun onExtractLog(line: String) {
        logListener?.invoke(line)
    }

    external fun setupXZ(path: String): Boolean
    external fun extractKali(path: String): Boolean
    external fun uninstallKali(): Boolean
    external fun getKaliVersion(): Array<String>

    external fun getRuntimeArgs(path: String): Array<String>
    external fun getPruntimeEnv(path: String): Array<String>
}