package debugger

class Outer {
    fun outerMethod() {
        val inOuter = 1
    }

    class Nested {
        fun nestedMethod() {
            val inNested = 2
        }
    }

    companion object {
        fun companionMethod() {
            val inCompanion = 3
        }
    }
}

object TopLevelObject {
    fun objectMethod() {
        val inObject = 4
    }
}

fun topLevelFunction() {
    val inFunction = 5
}
