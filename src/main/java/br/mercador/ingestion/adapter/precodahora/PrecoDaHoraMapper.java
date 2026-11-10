package br.mercador.ingestion.adapter.precodahora;

import br.mercador.ingestion.ObservacaoBruta;
import br.mercador.ingestion.ResultadoMapeamento;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Traduz a resposta da fonte para o dominio, aplicando as regras de saneamento
 * descobertas na analise das capturas reais (ADR-011).
 *
 * <p>O saneamento mora aqui, na fronteira, e nao no dominio: o contrato de
 * {@code PriceSourcePort} garante que toda observacao devolvida ja tem GTIN
 * valido, coordenada confiavel e idade correta.
 */
public final class PrecoDaHoraMapper {

    private static final Logger log = LoggerFactory.getLogger(PrecoDaHoraMapper.class);

    /**
     * A fonte usa espaco no lugar do 'T' do ISO-8601:
     * {@code "2026-09-16 23:08:08-00:00"}.
     */
    private static final DateTimeFormatter FORMATO =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ssXXX");

    /**
     * A fonte mistura rotulos de unidade livres. Os sufixos numericos ("PCT9",
     * "UND9") sao codigo interno do emitente e aparecem nas capturas reais.
     * FD (fardo) e CX (caixa) NAO sao normalizados de proposito: sao embalagem
     * de atacado e precisam continuar distinguiveis da unidade de consumo.
     *
     * <p>PT (pote) e FRC (frasco) entraram depois do censo de 30/09/2026, que
     * trouxe `MANTEIGA COM SAL DAVACA 200G` como PT e `OLEO SOJA SOYA` como
     * FRC9 - os dois sao embalagem de consumo, como PC e PCT, e sem eles o
     * mesmo GTIN carrega tres rotulos de unidade diferentes na base.
     *
     * <p>BDJ (bandeja, BDJ9 no Atacadao) e PACOTE entraram com o censo de
     * 10/11/2026 (coxa de frango e farinha de trigo), pelo mesmo motivo.
     */
    private static final Map<String, String> UNIDADES = Map.ofEntries(
            Map.entry("UN", "UN"),
            Map.entry("UND", "UN"),
            Map.entry("UND9", "UN"),
            Map.entry("UNID", "UN"),
            Map.entry("UNIDADE", "UN"),
            Map.entry("PC", "UN"),
            Map.entry("PCT", "UN"),
            Map.entry("PCT9", "UN"),
            Map.entry("PT", "UN"),
            Map.entry("FRC", "UN"),
            Map.entry("BDJ", "UN"),
            Map.entry("PACOTE", "UN"),
            Map.entry("KG", "KG"),
            Map.entry("G", "G"),
            Map.entry("L", "L"),
            Map.entry("ML", "ML")
    );

    /** Sequencial interno do emitente grudado no fim do rotulo da unidade. */
    private static final java.util.regex.Pattern SUFIXO_NUMERICO =
            java.util.regex.Pattern.compile("\\d+$");

    private PrecoDaHoraMapper() {
    }

    /** Mapeia com os limiares padrao. Ver {@link PoliticaDeSaneamento}. */
    public static ResultadoMapeamento mapear(RespostaPrecoDaHora resposta) {
        return mapear(resposta, PoliticaDeSaneamento.padrao());
    }

    public static ResultadoMapeamento mapear(RespostaPrecoDaHora resposta,
                                             PoliticaDeSaneamento politica) {
        Objects.requireNonNull(resposta, "resposta");
        Objects.requireNonNull(politica, "politica");
        if (resposta.resultado() == null || resposta.resultado().isEmpty()) {
            return ResultadoMapeamento.vazio();
        }

        Instant coletadoEm = OffsetDateTime.parse(resposta.dataConsulta(), FORMATO).toInstant();

        List<ObservacaoBruta> saida = new ArrayList<>();
        int semGtin = 0;
        int geoDuvidosa = 0;
        int incompletos = 0;
        int descontoImplausivel = 0;

        for (RespostaPrecoDaHora.Registro registro : resposta.resultado()) {
            var produto = registro.produto();
            var estabelecimento = registro.estabelecimento();

            // REGRA 1 - sem GTIN, o codProduto e local a loja (CNPJ +
            // sequencial) e nao permite comparar precos entre estabelecimentos.
            if (produto == null || produto.gtin() == null) {
                semGtin++;
                continue;
            }

            if (estabelecimento == null
                    || estabelecimento.cnpj() == null
                    || estabelecimento.latitude() == null
                    || estabelecimento.longitude() == null
                    || estabelecimento.codMunicipio() == null
                    || produto.data() == null
                    || (produto.precoUnitario() == null
                        && produto.precoLiquido() == null)) {
                incompletos++;
                continue;
            }

            // REGRA 2 - coordenada de geocodificacao duvidosa e descartada.
            Double tentativa = estabelecimento.tentativa();
            if (tentativa != null && tentativa >= politica.tentativaMaxima()) {
                geoDuvidosa++;
                continue;
            }

            // REGRA 3 - a idade vem de dataConsulta - data. O campo timeSpan da
            // fonte descarta o componente de dias (timeSpan = idade mod 86400)
            // e faria uma observacao de 2 dias parecer ter 2 horas.
            Instant dataVenda = OffsetDateTime.parse(produto.data(), FORMATO).toInstant();

            // REGRA 4 - desconto grande demais para ser promocao (Achado 68).
            // Cada descarte e registrado individualmente, e nao apenas contado,
            // porque o limiar e PROVISORIO: sem o valor de cada caso descartado
            // nao ha como recalibra-lo depois. Sai caro? Nao: a regra pegou 1
            // observacao em 806 na base manual.
            BigDecimal efetivo = precoEfetivo(produto);
            if (politica.descontoImplausivel(produto.precoUnitario(), efetivo)) {
                descontoImplausivel++;
                log.warn("Desconto implausivel descartado: gtin={} '{}' em {} ({}) - "
                                + "unitario {} -> efetivo {} ({}% de desconto, limiar {}%)",
                        produto.gtin(), produto.descricao(),
                        estabelecimento.nomeEstabelecimento(), estabelecimento.cnpj(),
                        produto.precoUnitario(), efetivo,
                        PoliticaDeSaneamento
                                .descontoRelativo(produto.precoUnitario(), efetivo)
                                .movePointRight(2),
                        politica.descontoMaximoRelativo().movePointRight(2));
                continue;
            }

            saida.add(new ObservacaoBruta(
                    produto.gtin(),
                    produto.descricao(),
                    produto.ncm(),
                    produto.ncmGrupo(),
                    normalizarUnidade(produto.unidade()),
                    efetivo,
                    dataVenda,
                    coletadoEm,
                    produto.cod_nfce(),
                    estabelecimento.cnpj(),
                    estabelecimento.nomeEstabelecimento(),
                    estabelecimento.endLogradouro(),
                    estabelecimento.endNumero(),
                    estabelecimento.bairro(),
                    estabelecimento.cep(),
                    estabelecimento.municipio(),
                    estabelecimento.codMunicipio(),
                    estabelecimento.uf(),
                    estabelecimento.latitude(),
                    estabelecimento.longitude(),
                    tentativa));
        }

        return new ResultadoMapeamento(
                saida, resposta.resultado().size(),
                semGtin, geoDuvidosa, incompletos, descontoImplausivel);
    }

    /** O mesmo GTIN aparece como UN e UNID em lojas diferentes. */
    /**
     * O que o consumidor paga. Varias notas trazem desconto: usar o preco
     * unitario cheio superestimaria a cesta e distorceria a comparacao entre
     * mercados. Preferencia: preco liquido informado > unitario - desconto >
     * unitario.
     */
    static BigDecimal precoEfetivo(RespostaPrecoDaHora.Produto produto) {
        if (produto.precoLiquido() != null
                && produto.precoLiquido().signum() > 0) {
            return produto.precoLiquido();
        }
        if (produto.precoUnitario() != null
                && produto.desconto() != null
                && produto.desconto().signum() > 0) {
            BigDecimal liquido = produto.precoUnitario().subtract(produto.desconto());
            if (liquido.signum() > 0) {
                return liquido;
            }
        }
        return produto.precoUnitario();
    }

    static String normalizarUnidade(String bruta) {
        if (bruta == null) {
            return null;
        }
        String chave = bruta.trim().toUpperCase();
        String direta = UNIDADES.get(chave);
        if (direta != null) {
            return direta;
        }
        // O emitente cola um sequencial interno no rotulo da unidade: "UND9",
        // "PCT9" e "UN0001" sao todos a mesma unidade de consumo. Cada captura
        // nova trazia mais um sufixo, entao a regra vale mais que a lista:
        // tenta de novo sem os digitos finais. So digitos FINAIS sao removidos,
        // para nao transformar "500G" em "500".
        String semSufixo = SUFIXO_NUMERICO.matcher(chave).replaceAll("");
        if (!semSufixo.equals(chave) && !semSufixo.isEmpty()) {
            String porRegra = UNIDADES.get(semSufixo);
            if (porRegra != null) {
                return porRegra;
            }
        }
        // Desconhecida: devolve como veio, para nao inventar equivalencia.
        // E o caso do FD (fardo), que fica de fora da tabela de proposito.
        return chave;
    }
}
