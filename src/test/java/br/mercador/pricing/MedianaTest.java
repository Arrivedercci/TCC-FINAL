package br.mercador.pricing;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A mediana da imputacao por classe tem de ser a MESMA funcao que o Postgres
 * usa na view materializada: {@code PERCENTILE_CONT(0.5)}, com interpolacao.
 *
 * <p>Se aqui fosse {@code PERCENTILE_DISC} — um dos valores observados —, o
 * modo SKU (que le da view) e o modo classe (que calcula em memoria) daria
 * numeros diferentes para a mesma amostra, e a comparacao dos bracos do
 * experimento mediria a diferenca entre duas medianas em vez da diferenca entre
 * duas politicas de substituicao.
 */
@DisplayName("mediana de imputacao")
class MedianaTest {

    private static BigDecimal mediana(String... valores) {
        try {
            Class<?> leitor = Class.forName(
                    "br.mercador.pricing.persistence.PrecoVigenteReader");
            Method m = leitor.getDeclaredMethod("mediana", List.class);
            m.setAccessible(true);
            return (BigDecimal) m.invoke(null,
                    java.util.Arrays.stream(valores).map(BigDecimal::new).toList());
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    @Test
    @DisplayName("amostra impar devolve o valor central")
    void impar() {
        assertThat(mediana("3.00", "1.00", "2.00")).isEqualByComparingTo("2.00");
    }

    @Test
    @DisplayName("amostra par interpola, como PERCENTILE_CONT")
    void par() {
        // PERCENTILE_DISC devolveria 2.00; interpolando, 2.50.
        assertThat(mediana("1.00", "2.00", "3.00", "4.00")).isEqualByComparingTo("2.50");
    }

    @Test
    @DisplayName("um valor so e ele mesmo: o caso de uma marca na classe")
    void umValor() {
        assertThat(mediana("7.49")).isEqualByComparingTo("7.49");
    }

    @Test
    @DisplayName("nao depende da ordem de entrada")
    void ordemNaoImporta() {
        assertThat(mediana("4.00", "1.00", "3.00", "2.00"))
                .isEqualByComparingTo(mediana("1.00", "2.00", "3.00", "4.00"));
    }
}
