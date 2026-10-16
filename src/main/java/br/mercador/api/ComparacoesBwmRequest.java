package br.mercador.api;

import br.mercador.recommendation.domain.ComparacoesBwm;
import br.mercador.recommendation.domain.Criterio;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * As respostas do BWM como o cliente as envia.
 *
 * <p>Os limites 1 a 9 estão anotados aqui <b>e</b> validados no construtor de
 * {@link ComparacoesBwm}. Não é redundância inútil: a anotação dá a mensagem de
 * campo que o formulário precisa, e a invariante de domínio protege quem chamar
 * o domínio por outro caminho — a carga de um questionário, por exemplo.
 */
public record ComparacoesBwmRequest(
        @NotBlank(message = "informe o critério mais importante")
        String melhor,

        @NotBlank(message = "informe o critério menos importante")
        String pior,

        @Min(value = 1, message = "a escala vai de 1 a 9")
        @Max(value = 9, message = "a escala vai de 1 a 9")
        int melhorSobreMedio,

        @Min(value = 1, message = "a escala vai de 1 a 9")
        @Max(value = 9, message = "a escala vai de 1 a 9")
        int melhorSobrePior,

        @Min(value = 1, message = "a escala vai de 1 a 9")
        @Max(value = 9, message = "a escala vai de 1 a 9")
        int medioSobrePior
) {

    public ComparacoesBwm paraDominio() {
        return new ComparacoesBwm(
                criterio(melhor, "melhor"),
                criterio(pior, "pior"),
                melhorSobreMedio,
                melhorSobrePior,
                medioSobrePior);
    }

    /**
     * {@code Criterio.valueOf} lançaria {@code IllegalArgumentException} com a
     * mensagem "No enum constant ...", que não ajuda ninguém. Aqui o erro diz
     * quais são os valores aceitos.
     */
    private static Criterio criterio(String nome, String campo) {
        try {
            return Criterio.valueOf(nome.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(
                    "%s: '%s' não é um critério. Use um de: %s"
                            .formatted(campo, nome, Arrays.stream(Criterio.values())
                                    .map(Enum::name)
                                    .collect(Collectors.joining(", "))));
        }
    }
}
