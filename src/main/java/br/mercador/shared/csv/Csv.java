package br.mercador.shared.csv;

import java.util.ArrayList;
import java.util.List;

/**
 * Leitura e escrita de CSV com campos entre aspas.
 *
 * <p>Existe por causa de um bug real: a categoria {@code "FARINHAS, FECULAS E
 * MASSAS"} vem assim, com virgula, do proprio campo {@code ncmGrupo} da fonte.
 * Um {@code split(",")} ingenuo parte esse campo em dois e desloca todas as
 * colunas seguintes - o erro aparece varias colunas depois, como um numero que
 * nao converte, e custa caro para diagnosticar.
 *
 * <p>Implementa o suficiente do RFC 4180: campos entre aspas podem conter
 * virgulas, e {@code ""} dentro de um campo citado representa uma aspa literal.
 */
public final class Csv {

    private Csv() {
    }

    /** Divide uma linha respeitando campos entre aspas. */
    public static List<String> dividir(String linha) {
        List<String> campos = new ArrayList<>();
        StringBuilder atual = new StringBuilder();
        boolean dentroDeAspas = false;

        for (int i = 0; i < linha.length(); i++) {
            char c = linha.charAt(i);

            if (dentroDeAspas) {
                if (c == '"') {
                    boolean aspaEscapada = i + 1 < linha.length() && linha.charAt(i + 1) == '"';
                    if (aspaEscapada) {
                        atual.append('"');
                        i++;
                    } else {
                        dentroDeAspas = false;
                    }
                } else {
                    atual.append(c);
                }
            } else if (c == '"') {
                dentroDeAspas = true;
            } else if (c == ',') {
                campos.add(atual.toString());
                atual.setLength(0);
            } else {
                atual.append(c);
            }
        }
        campos.add(atual.toString());
        return campos;
    }

    /** Envolve em aspas quando o campo contem virgula, aspas ou quebra de linha. */
    public static String escapar(String campo) {
        if (campo == null) {
            return "";
        }
        if (campo.indexOf(',') < 0 && campo.indexOf('"') < 0 && campo.indexOf('\n') < 0) {
            return campo;
        }
        return '"' + campo.replace("\"", "\"\"") + '"';
    }

    /** Monta uma linha escapando cada campo. */
    public static String linha(Object... campos) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < campos.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(escapar(campos[i] == null ? "" : campos[i].toString()));
        }
        return sb.toString();
    }
}
