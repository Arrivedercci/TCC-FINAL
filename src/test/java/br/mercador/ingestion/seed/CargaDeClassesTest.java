package br.mercador.ingestion.seed;

import br.mercador.ingestion.persistence.ClasseDeProdutoRepository.ProdutoClasseSeed;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * As recusas da leitura do catalogo de classes.
 *
 * <p>Sem banco e sem tocar nos CSVs do projeto: o que estas verificacoes barram
 * nao da erro na hora: entra no banco calado e reaparece depois como numero
 * errado na analise ou como duas linhas identicas na tela.
 */
class CargaDeClassesTest {

    private static final String CLASSES = """
            slug,rotulo,unidade_medida,quantidade_embalagem
            leite-uht-integral-1l,Leite UHT integral 1 L,L,1.000
            """;

    private static final String CABECALHO =
            "gtin,classe_slug,marca,apresentacao,unidade_medida,quantidade_embalagem,"
                    + "no_orcamento,motivo_exclusao,status\n";

    /** Os dois codigos reais de leite Betania, o caso que motivou a V3. */
    private static final String COM_TAMPA =
            "7898403782387,leite-uht-integral-1l,Betânia,integral 1 L com tampa,L,1.000,sim,,";
    private static final String SEM_TAMPA =
            "7898403780130,leite-uht-integral-1l,Betânia,integral 1 L,L,1.000,sim,,";

    private static CargaDeClasses.Catalogo ler(String... linhasDoMapeamento) throws IOException {
        return CargaDeClasses.lerDe(
                new BufferedReader(new StringReader(CLASSES)),
                new BufferedReader(new StringReader(
                        CABECALHO + String.join("\n", linhasDoMapeamento) + "\n")));
    }

    @Test
    @DisplayName("a apresentacao curada chega ao seed, e nao so a gramatura derivada dela")
    void apresentacaoChegaAoSeed() throws IOException {
        ProdutoClasseSeed seed = ler(COM_TAMPA).mapeamento().getFirst();

        assertThat(seed.apresentacao()).isEqualTo("integral 1 L com tampa");
        assertThat(seed.unidadeMedida()).isEqualTo("L");
        assertThat(seed.marca()).isEqualTo("Betânia");
    }

    @Test
    @DisplayName("mesma marca com apresentacoes diferentes e o caso normal")
    void mesmaMarcaComApresentacoesDiferentes() throws IOException {
        var catalogo = ler(COM_TAMPA, SEM_TAMPA);

        // Dois GTINs da mesma marca na mesma classe NAO sao erro: e o que a
        // Betania, a Finna, a Sadia e a Seara fazem de verdade na base. O que a
        // V3 conserta e so a tela nao ter como distinguir os dois.
        assertThat(catalogo.mapeamento()).hasSize(2);
        assertThat(catalogo.mapeamento()).extracting(ProdutoClasseSeed::apresentacao)
                .containsExactly("integral 1 L com tampa", "integral 1 L");
    }

    @Test
    @DisplayName("apresentacao repetida na mesma classe derruba a carga e nomeia os dois GTINs")
    void apresentacaoRepetidaDerrubaACarga() {
        String clone =
                "7898403780130,leite-uht-integral-1l,Betânia,integral 1 L com tampa,L,1.000,sim,,";

        assertThatThrownBy(() -> ler(COM_TAMPA, clone))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("7898403782387")
                .hasMessageContaining("7898403780130")
                .hasMessageContaining("leite-uht-integral-1l")
                // A mensagem tem de dizer o que fazer, nao so o que esta errado.
                .hasMessageContaining("Transcreva o que diferencia os dois");
    }

    @Test
    @DisplayName("acento e caixa nao escondem a repeticao")
    void acentoECaixaNaoEscondemARepeticao() {
        // "BETANIA" e "Betânia" sao a mesma marca para quem olha a tela, e e a
        // tela que esta verificacao protege. Comparar texto cru deixaria passar
        // exatamente o caso que ela existe para pegar.
        String disfarcado =
                "7898403780130,leite-uht-integral-1l,BETANIA,INTEGRAL 1 L COM TAMPA,L,1.000,sim,,";

        assertThatThrownBy(() -> ler(COM_TAMPA, disfarcado))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("mesma apresentacao");
    }

    @Test
    @DisplayName("linha fora do orcamento nao conta para a repeticao")
    void foraDoOrcamentoNaoContaParaARepeticao() throws IOException {
        // Excluido e excluido: nao vai para o banco, nao aparece na tela, e nao
        // pode derrubar a carga por colidir com quem ficou. A manteiga Aviacao
        // tem dois codigos excluidos com apresentacao parecida.
        String excluido =
                "7898403780130,leite-uht-integral-1l,Betânia,integral 1 L com tampa,L,1.000,"
                        + "nao,fora do corte,";

        var catalogo = ler(COM_TAMPA, excluido);

        assertThat(catalogo.mapeamento()).hasSize(1);
        assertThat(catalogo.foraDoOrcamento()).isEqualTo(1);
    }

    @Test
    @DisplayName("gramatura declarada sem apresentacao e contradicao e derruba a carga")
    void gramaturaSemApresentacaoDerrubaACarga() {
        // A gramatura e DERIVADA da apresentacao. Ter uma sem a outra significa
        // que alguem digitou a unidade a mao, e e justamente a transcricao a
        // mao que a 2.3 existe para conferir.
        String semTexto = "7898403782387,leite-uht-integral-1l,Betânia,,L,1.000,sim,,";

        assertThatThrownBy(() -> ler(semTexto))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("nao tem apresentacao")
                .hasMessageContaining("DERIVADA");
    }

    @Test
    @DisplayName("sem gramatura continua sendo aviso e modo SKU, nao recusa")
    void semGramaturaContinuaSendoAviso() throws IOException {
        // Comportamento ANTERIOR, preservado de proposito: GTIN cuja descricao
        // nao diz o tamanho fica sem classe e segue no modo por SKU. Recusar a
        // carga por isso tiraria da base produtos que funcionam.
        String semGramatura =
                "7896045106851,leite-uht-integral-1l,Melitta,gourmet,,,sim,,";

        var catalogo = ler(semGramatura);

        assertThat(catalogo.mapeamento()).isEmpty();
        assertThat(catalogo.semGramatura()).isEqualTo(1);
    }

    @Test
    @DisplayName("classe que nao existe em classes.csv derruba a carga")
    void classeDesconhecidaDerrubaACarga() {
        String outraClasse =
                "7896005800362,cafe-torrado-moido-250g,Melitta,tradicional 250 g,G,250.000,sim,,";

        assertThatThrownBy(() -> ler(outraClasse))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("nao existe em classes.csv");
    }
}
