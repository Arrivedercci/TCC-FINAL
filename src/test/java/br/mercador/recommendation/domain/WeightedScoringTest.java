package br.mercador.recommendation.domain;

import org.assertj.core.data.Offset;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class WeightedScoringTest {

    /** Sem aparo e sem piso: a soma ponderada pura, para resultados previsiveis. */
    private final ScoringStrategy motor = new WeightedScoring(1.0, 0.0);

    private static CandidatoMercado mercado(String cnpj, String custo, double km, double completude) {
        return new CandidatoMercado(cnpj, "Mercado " + cnpj, "Centro",
                new BigDecimal(custo), km, completude, List.of());
    }

    @Test
    @DisplayName("lista vazia devolve ranking vazio")
    void sem_candidatos() {
        assertThat(motor.ranquear(List.of(), Pesos.padrao())).isEmpty();
    }

    @Test
    @DisplayName("um unico candidato nao produz NaN")
    void candidato_unico() {
        var r = motor.ranquear(List.of(mercado("A", "100.00", 5, 1.0)), Pesos.padrao());

        assertThat(r).hasSize(1);
        assertThat(r.get(0).score()).isNotNaN().isEqualTo(0.0);
        assertThat(r.get(0).nota()).isEqualTo(100.0);
    }

    @Test
    @DisplayName("todos empatados: scores iguais, sem divisao por zero")
    void empate_total() {
        var r = motor.ranquear(List.of(
                mercado("A", "100.00", 5, 0.8),
                mercado("B", "100.00", 5, 0.8)), Pesos.padrao());

        assertThat(r).allSatisfy(a -> assertThat(a.score()).isNotNaN());
        assertThat(r.get(0).score()).isEqualTo(r.get(1).score());
    }

    @Test
    @DisplayName("CORRECAO DE SINAL: com preco e distancia iguais, o mais completo vence")
    void completude_tem_direcao_correta() {
        var r = motor.ranquear(List.of(
                mercado("INCOMPLETO", "100.00", 5, 0.40),
                mercado("COMPLETO", "100.00", 5, 1.00)), Pesos.padrao());

        assertThat(r.get(0).mercado().cnpj()).isEqualTo("COMPLETO");
        assertThat(r.get(0).score()).isLessThan(r.get(1).score());
    }

    @Test
    @DisplayName("mercado dominante vence com qualquer conjunto de pesos valido")
    void dominante_sempre_vence() {
        var candidatos = List.of(
                mercado("DOMINANTE", "80.00", 1.0, 1.00),
                mercado("CARO", "150.00", 4.0, 0.90),
                mercado("LONGE", "95.00", 12.0, 0.95));

        List<Pesos> variacoes = List.of(
                Pesos.padrao(),
                new Pesos(1.0, 0.0, 0.0),
                new Pesos(0.0, 1.0, 0.0),
                new Pesos(0.0, 0.0, 1.0),
                new Pesos(0.34, 0.33, 0.33));

        for (Pesos pesos : variacoes) {
            assertThat(motor.ranquear(candidatos, pesos).get(0).mercado().cnpj())
                    .as("pesos %s", pesos)
                    .isEqualTo("DOMINANTE");
        }
    }

    @Test
    @DisplayName("nota e a forma de beneficio: nota = (1 - score) * 100")
    void equivalencia_entre_as_duas_formas() {
        var r = motor.ranquear(List.of(
                mercado("A", "100.00", 2, 0.9),
                mercado("B", "140.00", 8, 0.6)), Pesos.padrao());

        for (Avaliacao a : r) {
            assertThat(a.score() + a.nota() / 100.0).isCloseTo(1.0, Offset.offset(1e-9));
        }
    }

    @Test
    @DisplayName("as contribuicoes somam exatamente o score - base da explicabilidade")
    void contribuicoes_somam_o_score() {
        var r = motor.ranquear(List.of(
                mercado("A", "100.00", 2, 0.9),
                mercado("B", "140.00", 8, 0.6)), Pesos.padrao());

        for (Avaliacao a : r) {
            double soma = a.contribuicao().values().stream().mapToDouble(Double::doubleValue).sum();
            assertThat(soma).isCloseTo(a.score(), Offset.offset(1e-9));
        }
    }

    @Test
    @DisplayName("o ranking sai ordenado do melhor para o pior")
    void ordenacao_crescente_por_score() {
        var r = motor.ranquear(List.of(
                mercado("C", "200.00", 15, 0.5),
                mercado("A", "80.00", 1, 1.0),
                mercado("B", "120.00", 6, 0.8)), Pesos.padrao());

        assertThat(r).extracting(Avaliacao::score).isSorted();
        assertThat(r.get(0).mercado().cnpj()).isEqualTo("A");
    }

    @Test
    @DisplayName("peso 100% em preco ignora distancia e completude")
    void peso_total_em_preco() {
        var r = motor.ranquear(List.of(
                mercado("BARATO_LONGE", "50.00", 30, 0.3),
                mercado("CARO_PERTO", "500.00", 0.5, 1.0)),
                new Pesos(1.0, 0.0, 0.0));

        assertThat(r.get(0).mercado().cnpj()).isEqualTo("BARATO_LONGE");
    }

    // -----------------------------------------------------------------
    // Compensacao total - a fraqueza conhecida da soma ponderada
    // -----------------------------------------------------------------

    @Test
    @DisplayName("SEM piso, um mercado que nao tem NENHUM item da lista vence por ser barato e perto")
    void compensacao_total_e_um_defeito_real() {
        var candidatos = List.of(
                mercado("VAZIO", "50.00", 1, 0.0),
                mercado("BOM", "60.00", 2, 1.0));

        var r = new WeightedScoring(1.0, 0.0).ranquear(candidatos, Pesos.padrao());

        // Pesos padrao: preco 0,50 / distancia 0,20 / completude 0,30
        //   VAZIO = 0,50*0 + 0,20*0 + 0,30*(1-0,0) = 0,30
        //   BOM   = 0,50*1 + 0,20*1 + 0,30*(1-1,0) = 0,70
        assertThat(r.get(0).mercado().cnpj()).isEqualTo("VAZIO");
        assertThat(r.get(0).score()).isCloseTo(0.30, Offset.offset(1e-9));
        assertThat(r.get(1).score()).isCloseTo(0.70, Offset.offset(1e-9));
    }

    @Test
    @DisplayName("COM piso de completude, o mercado vazio e eliminado antes da pontuacao")
    void piso_de_completude_corrige_a_compensacao() {
        var candidatos = List.of(
                mercado("VAZIO", "50.00", 1, 0.0),
                mercado("BOM", "60.00", 2, 1.0));

        var r = new WeightedScoring(1.0, 0.5).ranquear(candidatos, Pesos.padrao());

        assertThat(r).hasSize(1);
        assertThat(r.get(0).mercado().cnpj()).isEqualTo("BOM");
    }

    @Test
    @DisplayName("quando nenhum mercado atinge o piso, o motor devolve vazio em vez de baixar o criterio sozinho")
    void piso_pode_eliminar_todos() {
        var r = new WeightedScoring(1.0, 0.5)
                .ranquear(List.of(mercado("A", "10.00", 1, 0.1)), Pesos.padrao());

        assertThat(r).isEmpty();
    }

    @Test
    @DisplayName("o construtor padrao ja vem com piso de 0,5")
    void padrao_tem_piso() {
        var r = new WeightedScoring().ranquear(
                List.of(mercado("VAZIO", "50.00", 1, 0.0)), Pesos.padrao());

        assertThat(r).isEmpty();
    }

    @Test
    @DisplayName("semPisoDeCompletude() reproduz a soma ponderada pura, para os experimentos")
    void fabrica_sem_piso() {
        var r = WeightedScoring.semPisoDeCompletude().ranquear(
                List.of(mercado("VAZIO", "50.00", 1, 0.0), mercado("BOM", "60.00", 2, 1.0)),
                Pesos.padrao());

        assertThat(r).hasSize(2);
    }

    @Test
    @DisplayName("rejeita piso fora de [0,1]")
    void valida_piso() {
        org.assertj.core.api.Assertions
                .assertThatThrownBy(() -> new WeightedScoring(0.95, 1.5))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
