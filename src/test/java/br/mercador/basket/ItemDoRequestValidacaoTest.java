package br.mercador.basket;

import br.mercador.api.RecomendacaoRequest;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * As mesmas regras da ADR-013 5, mas na forma que devolve mensagem de campo ao
 * cliente: {@code @AssertTrue} no record do item, que vira 400 com o nome do
 * campo em vez de uma mensagem solta.
 *
 * <p>Isto nao duplica {@link ResolvedorDeItensTest} sem motivo. O resolvedor
 * protege quem chama o servico sem passar por HTTP — o runner do experimento,
 * por exemplo. Estas anotacoes e que fazem o cliente HTTP receber um 400
 * legivel. As duas camadas precisam concordar, e por isso as duas sao testadas.
 */
@DisplayName("validacao do item do request")
class ItemDoRequestValidacaoTest {

    private static final Validator VALIDADOR;

    static {
        try (ValidatorFactory fabrica = Validation.buildDefaultValidatorFactory()) {
            VALIDADOR = fabrica.getValidator();
        }
    }

    private static Set<String> violacoes(RecomendacaoRequest.Item item) {
        return VALIDADOR.validate(item).stream()
                .map(v -> v.getMessage())
                .collect(java.util.stream.Collectors.toSet());
    }

    @Test
    @DisplayName("so gtin: a forma que o app e o ps1 mandam hoje, continua valida")
    void soGtin() {
        assertThat(violacoes(new RecomendacaoRequest.Item(
                7898403782387L, null, null, 6))).isEmpty();
    }

    @Test
    @DisplayName("so classe e valido")
    void soClasse() {
        assertThat(violacoes(new RecomendacaoRequest.Item(
                null, "acucar-cristal-1kg", null, 3))).isEmpty();
    }

    @Test
    @DisplayName("classe com gtinsAceitos e valido")
    void classeComAceitos() {
        assertThat(violacoes(new RecomendacaoRequest.Item(
                null, "cafe-torrado-moido-250g", Set.of(7891021006071L), 2))).isEmpty();
    }

    @Test
    @DisplayName("gtin e classe juntos: 400")
    void ambos() {
        assertThat(violacoes(new RecomendacaoRequest.Item(
                7898403782387L, "leite-uht-integral-1l", null, 1)))
                .contains("informe exatamente um entre 'gtin' e 'classe'");
    }

    @Test
    @DisplayName("nenhum dos dois: 400")
    void nenhum() {
        assertThat(violacoes(new RecomendacaoRequest.Item(null, null, null, 1)))
                .contains("informe exatamente um entre 'gtin' e 'classe'");
    }

    @Test
    @DisplayName("gtinsAceitos sem classe: 400")
    void aceitosSemClasse() {
        assertThat(violacoes(new RecomendacaoRequest.Item(
                7898403782387L, null, Set.of(7898403782387L), 1)))
                .anyMatch(m -> m.contains("'gtinsAceitos' so faz sentido com 'classe'"));
    }

    @Test
    @DisplayName("gtinsAceitos vazio: 400, e nao 'todas'")
    void aceitosVazio() {
        // Vazio seria "aceito nenhuma marca". Tratar como "todas" seria o
        // oposto do que o campo diz.
        assertThat(violacoes(new RecomendacaoRequest.Item(
                null, "leite-uht-integral-1l", Set.of(), 1)))
                .anyMatch(m -> m.contains("nao pode ser vazio"));
    }

    @Test
    @DisplayName("quantidade zero: 400")
    void quantidadeZero() {
        assertThat(violacoes(new RecomendacaoRequest.Item(
                7898403782387L, null, null, 0)))
                .contains("quantidade deve ser positiva");
    }

    @Test
    @DisplayName("gtin negativo: 400")
    void gtinNegativo() {
        assertThat(violacoes(new RecomendacaoRequest.Item(-1L, null, null, 1)))
                .contains("gtin invalido");
    }
}
