import app.spielraum.core.Demo
import java.io.File
import java.time.LocalDate

/** writes the demo Volksbank CSV (12 months up to today) for the import test of test/android/e2e.py */
fun main(args: Array<String>) {
    File(args[0]).writeBytes(Demo.volksbankCsv(LocalDate.now()))
}
