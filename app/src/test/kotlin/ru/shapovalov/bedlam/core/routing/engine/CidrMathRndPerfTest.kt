package ru.shapovalov.bedlam.core.routing.engine

import org.junit.jupiter.api.Test
import ru.shapovalov.bedlam.core.routing.domain.model.Cidr
import kotlin.system.measureTimeMillis

class CidrMathRndPerfTest {

    @Test
    fun benchmarkCoalesceAndSubtractApi29To32Path() {
        val base = listOf(Cidr.parseV4("0.0.0.0/0"))
        for (count in listOf(200, 500, 1000, 2000, 4000)) {
            val cidrs = List(count) { i ->
                val a = 1 + (i * 37) % 220
                val b = (i * 73) % 256
                val c = (i * 19) % 256
                Cidr.parseV4("$a.$b.$c.0/24")
            }
            val coalesceMs = measureTimeMillis {
                CidrMath.coalesce(cidrs)
            }
            var subtractedCount = 0
            val subtractMs = measureTimeMillis {
                subtractedCount = CidrMath.subtract(base, cidrs).size
            }
            println("CIDR_PERF count=$count coalesceMs=$coalesceMs subtractMs=$subtractMs resultRoutes=$subtractedCount")
            org.junit.jupiter.api.Assertions.assertTrue(
                subtractMs < 1_000,
                "CidrMath.subtract($count) took ${subtractMs}ms",
            )
        }
    }
}
