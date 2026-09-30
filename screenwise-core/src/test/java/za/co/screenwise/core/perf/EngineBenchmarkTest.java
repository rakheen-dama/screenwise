package za.co.screenwise.core.perf;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.openjdk.jmh.annotations.Benchmark;

class EngineBenchmarkTest {

    @Test
    void theNamedBenchmarksAreExactlyTheBenchmarkMethods() {
        assertThat(Arrays.stream(EngineBenchmark.class.getMethods())
                        .filter(method -> method.isAnnotationPresent(Benchmark.class))
                        .map(Method::getName))
                .containsExactlyInAnyOrderElementsOf(EngineBenchmark.NAMES);
    }

    @Test
    void theCursorVisitsEveryNameOfTheCorpusInTurn() {
        EngineBenchmark.Cursor cursor = new EngineBenchmark.Cursor();

        for (int i = 0; i < EngineBenchmark.CORPUS_SIZE; i++) {
            assertThat(cursor.advance()).isEqualTo(i);
        }
        assertThat(cursor.advance()).isZero();
    }
}
