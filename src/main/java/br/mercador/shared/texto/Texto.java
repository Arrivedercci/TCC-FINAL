package br.mercador.shared.texto;

import java.text.Normalizer;
import java.util.Locale;

/**
 * Normalizacao de texto para COMPARACAO, nao para exibicao.
 *
 * <p>A fonte grava em caixa alta e com acentuacao irregular: a mesma marca sai
 * "Betânia", "BETANIA" e "Betania" em notas diferentes. Comparar os textos
 * crus faz dois registros do mesmo produto parecerem dois produtos — e, no
 * sentido oposto, faz uma verificacao de duplicidade deixar passar justamente o
 * caso que ela existe para pegar.
 *
 * <p>Existe em {@code shared} porque ja era usada em dois lugares com
 * proposito diferente — casar descricao na fonte offline e detectar
 * apresentacao repetida na carga de classes — e duas copias da regra divergem
 * na primeira correcao. E a mesma razao pela qual, no app, a regra de caixa de
 * nome mora em {@code core/texto.dart}.
 */
public final class Texto {

    private Texto() {
    }

    /**
     * Sem acento, em caixa alta, sem espaco nas pontas.
     *
     * <p>Caixa ALTA e nao baixa so por convencao: o que importa e ser a MESMA
     * para os dois lados da comparacao. A fonte ja vem em caixa alta, o que
     * deixa o resultado parecido com o dado cru e mais facil de ler num log.
     */
    public static String chaveDeComparacao(String texto) {
        if (texto == null) {
            return "";
        }
        return Normalizer.normalize(texto, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toUpperCase(Locale.ROOT)
                .trim();
    }
}
