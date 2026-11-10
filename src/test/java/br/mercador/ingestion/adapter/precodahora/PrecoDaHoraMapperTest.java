package br.mercador.ingestion.adapter.precodahora;

import br.mercador.ingestion.ObservacaoBruta;
import br.mercador.ingestion.ResultadoMapeamento;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.InputStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Testes contra uma captura REAL da fonte (fixture), sem tocar no servidor.
 * E o que permite desenvolver o adapter antes de qualquer autorizacao de coleta.
 */
class PrecoDaHoraMapperTest {

    private static ResultadoMapeamento resultado;

    @BeforeAll
    static void carregarFixture() throws Exception {
        ObjectMapper json = new ObjectMapper();
        try (InputStream in = PrecoDaHoraMapperTest.class
                .getResourceAsStream("/fixtures/precodahora-jujuba-salvador.json")) {
            RespostaPrecoDaHora resposta = json.readValue(in, RespostaPrecoDaHora.class);
            resultado = PrecoDaHoraMapper.mapear(resposta);
        }
    }

    @Test
    @DisplayName("dos 4 registros da fixture, 2 sao descartados pelas regras de saneamento")
    void filtra_registros_invalidos() {
        assertThat(resultado.aproveitados()).isEqualTo(2);
        assertThat(resultado.recebidos()).isEqualTo(4);
        assertThat(resultado.taxaAproveitamento()).isEqualTo(0.5);
    }

    @Test
    @DisplayName("os descartes sao CONTADOS, nao silenciosos (ADR-011)")
    void contabiliza_descartes() {
        assertThat(resultado.descartadosSemGtin()).isEqualTo(1);
        assertThat(resultado.descartadosGeoDuvidosa()).isEqualTo(1);
        assertThat(resultado.descartadosIncompletos()).isZero();
    }

    @Test
    @DisplayName("REGRA 1: registro sem GTIN e descartado - codProduto e local a loja")
    void descarta_sem_gtin() {
        // O descartado tinha codProduto "07027108000117979" e cnpj
        // "07027108000117": o codigo e o CNPJ mais um sequencial interno.
        assertThat(resultado.observacoes())
                .noneMatch(o -> "MERCADINHO CASA DAS BAIANAS".equals(o.nomeEstabelecimento()));
    }

    @Test
    @DisplayName("REGRA 2: coordenada com tentativa >= 3 e descartada")
    void descarta_geocodificacao_duvidosa() {
        // "FRANGOS E CIA" fica em VERA CRUZ, na Ilha de Itaparica - 14 km em
        // linha reta, do outro lado da Baia de Todos os Santos.
        assertThat(resultado.observacoes()).noneMatch(o -> o.municipioIbge() == 2933208);
        assertThat(resultado.observacoes()).allMatch(o -> o.municipioIbge() == 2927408);
    }

    @Test
    @DisplayName("REGRA 3: a idade vem de dataConsulta - data, NAO do campo timeSpan")
    void idade_ignora_o_campo_timespan() {
        ObservacaoBruta antiga = resultado.observacoes().stream()
                .filter(o -> o.gtin() == 7896451903235L)
                .findFirst()
                .orElseThrow();

        // data:         2026-09-14 20:23:05
        // dataConsulta: 2026-09-16 23:08:08
        // idade real:   2d 2h 45m 3s = 182.703 s
        assertThat(antiga.idade().toSeconds()).isEqualTo(182_703L);

        // A fixture traz timeSpan = 9903, que e so 2h45m03s: o campo DESCARTA o
        // componente de dias (timeSpan = idade mod 86400). Usa-lo faria uma
        // observacao de 2 dias parecer ter 2 horas.
        assertThat(antiga.idade().toSeconds() % 86_400L).isEqualTo(9_903L);
        assertThat(antiga.idade().toSeconds()).isNotEqualTo(9_903L);
    }

    @Test
    @DisplayName("unidades divergentes sao normalizadas: UNID -> UN")
    void normaliza_unidade() {
        ObservacaoBruta comUnid = resultado.observacoes().stream()
                .filter(o -> o.gtin() == 7896451903235L)
                .findFirst()
                .orElseThrow();

        assertThat(comUnid.unidade()).isEqualTo("UN");
    }

    @Test
    @DisplayName("os campos de estabelecimento chegam completos ao dominio")
    void mapeia_estabelecimento() {
        ObservacaoBruta o = resultado.observacoes().stream()
                .filter(x -> x.gtin() == 7890000440134L)
                .findFirst()
                .orElseThrow();

        assertThat(o.cnpj()).isEqualTo("40900674000167");
        assertThat(o.nomeEstabelecimento()).isEqualTo("PONTO DAS FESTAS");
        assertThat(o.bairro()).isEqualTo("PITUBA");
        assertThat(o.latitude()).isEqualTo(-13.0070252);
        assertThat(o.categoria()).isEqualTo("PAPELARIA");
        assertThat(o.chaveOrigem()).isEqualTo("23872045580");
    }

    @Test
    @DisplayName("normalizacao de unidade e case-insensitive e tolera espacos")
    void normalizacao_de_unidade_isolada() {
        assertThat(PrecoDaHoraMapper.normalizarUnidade(" unid ")).isEqualTo("UN");
        assertThat(PrecoDaHoraMapper.normalizarUnidade("UNIDADE")).isEqualTo("UN");
        assertThat(PrecoDaHoraMapper.normalizarUnidade("KG")).isEqualTo("KG");
        assertThat(PrecoDaHoraMapper.normalizarUnidade(null)).isNull();
        // Embalagem de consumo vista no censo de 30/09: pote e frasco.
        assertThat(PrecoDaHoraMapper.normalizarUnidade("PT")).isEqualTo("UN");
        assertThat(PrecoDaHoraMapper.normalizarUnidade("FRC9")).isEqualTo("UN");
        // Censo de 10/11: bandeja (BDJ9 no Atacadao) e PACOTE.
        assertThat(PrecoDaHoraMapper.normalizarUnidade("BDJ9")).isEqualTo("UN");
        assertThat(PrecoDaHoraMapper.normalizarUnidade("PACOTE")).isEqualTo("UN");
        // Atacado continua distinguivel: CX e FD nao viram UN.
        assertThat(PrecoDaHoraMapper.normalizarUnidade("CX")).isEqualTo("CX");
        assertThat(PrecoDaHoraMapper.normalizarUnidade("FD")).isEqualTo("FD");
    }
}
