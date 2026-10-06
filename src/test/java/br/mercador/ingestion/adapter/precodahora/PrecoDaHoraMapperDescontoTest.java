package br.mercador.ingestion.adapter.precodahora;

import br.mercador.ingestion.ResultadoMapeamento;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A REGRA 4 do mapper vista de fora, sobre uma captura que reproduz o caso
 * patologico da base manual de 30/09/2026 (Achado 68).
 */
class PrecoDaHoraMapperDescontoTest {

    private static ResultadoMapeamento mapear(PoliticaDeSaneamento politica) throws Exception {
        ObjectMapper json = new ObjectMapper();
        try (InputStream in = PrecoDaHoraMapperDescontoTest.class
                .getResourceAsStream("/fixtures/precodahora-desconto-implausivel.json")) {
            return PrecoDaHoraMapper.mapear(
                    json.readValue(in, RespostaPrecoDaHora.class), politica);
        }
    }

    @Test
    @DisplayName("dos 3 registros, so o arroz a R$ 0,97 e descartado")
    void descarta_so_o_implausivel() throws Exception {
        ResultadoMapeamento resultado = mapear(PoliticaDeSaneamento.padrao());

        assertThat(resultado.recebidos()).isEqualTo(3);
        assertThat(resultado.aproveitados()).isEqualTo(2);
        assertThat(resultado.descartadosDescontoImplausivel()).isEqualTo(1);
        assertThat(resultado.descartadosSemGtin()).isZero();
        assertThat(resultado.descartadosGeoDuvidosa()).isZero();
        assertThat(resultado.descartadosIncompletos()).isZero();

        assertThat(resultado.observacoes())
                .extracting(o -> o.gtin())
                .containsExactly(7891021006071L, 7897261800011L);
    }

    @Test
    @DisplayName("a promocao de 8% sobrevive com o preco liquido, nao com o unitario")
    void preserva_o_preco_pago_na_promocao() throws Exception {
        var cafe = mapear(PoliticaDeSaneamento.padrao()).observacoes().stream()
                .filter(o -> o.gtin() == 7891021006071L)
                .findFirst()
                .orElseThrow();

        assertThat(cafe.valor()).isEqualByComparingTo("12.99");
    }

    @Test
    @DisplayName("com o limiar desativado o arroz volta - a regra e o unico motivo do descarte")
    void limiar_desativado_recupera_a_observacao() throws Exception {
        var semRegra = new PoliticaDeSaneamento(
                PoliticaDeSaneamento.TENTATIVA_MAXIMA_PADRAO, BigDecimal.ONE);

        ResultadoMapeamento resultado = mapear(semRegra);

        assertThat(resultado.aproveitados()).isEqualTo(3);
        assertThat(resultado.descartadosDescontoImplausivel()).isZero();
    }
}
