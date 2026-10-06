package br.mercador.shared.csv;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CsvTest {

    @Test
    @DisplayName("REGRESSAO: categoria com virgula nao desloca as colunas")
    void categoria_com_virgula() {
        // "FARINHAS, FECULAS E MASSAS" vem assim, com virgula, do campo
        // ncmGrupo da propria fonte. Com split(",") ingenuo o campo parte em
        // dois, todas as colunas seguintes deslocam, e o erro so aparece la na
        // frente como um numero que nao converte.
        String linha = "7896019600118,MACARRAO 500G,19021900,"
                + "\"FARINHAS, FECULAS E MASSAS\",UN,3.70,2026-09-16T14:05:04Z";

        List<String> campos = Csv.dividir(linha);

        assertThat(campos).hasSize(7);
        assertThat(campos.get(3)).isEqualTo("FARINHAS, FECULAS E MASSAS");
        assertThat(campos.get(4)).isEqualTo("UN");
        assertThat(campos.get(5)).isEqualTo("3.70");
    }

    @Test
    @DisplayName("linha simples sem aspas")
    void sem_aspas() {
        assertThat(Csv.dividir("a,b,c")).containsExactly("a", "b", "c");
    }

    @Test
    @DisplayName("campo vazio e preservado")
    void campo_vazio() {
        assertThat(Csv.dividir("a,,c")).containsExactly("a", "", "c");
        assertThat(Csv.dividir("a,b,")).containsExactly("a", "b", "");
    }

    @Test
    @DisplayName("aspas duplicadas viram uma aspa literal")
    void aspa_escapada() {
        assertThat(Csv.dividir("\"diz \"\"ola\"\"\",b"))
                .containsExactly("diz \"ola\"", "b");
    }

    @Test
    @DisplayName("escapar so adiciona aspas quando precisa")
    void escapar_seletivo() {
        assertThat(Csv.escapar("SEM VIRGULA")).isEqualTo("SEM VIRGULA");
        assertThat(Csv.escapar("COM, VIRGULA")).isEqualTo("\"COM, VIRGULA\"");
        assertThat(Csv.escapar(null)).isEmpty();
    }

    @Test
    @DisplayName("ida e volta: escrever e ler devolve o original")
    void ida_e_volta() {
        String linha = Csv.linha(123L, "FARINHAS, FECULAS E MASSAS", "UN", 3.70);

        assertThat(Csv.dividir(linha))
                .containsExactly("123", "FARINHAS, FECULAS E MASSAS", "UN", "3.7");
    }
}
