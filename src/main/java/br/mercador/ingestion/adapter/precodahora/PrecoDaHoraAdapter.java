package br.mercador.ingestion.adapter.precodahora;

import br.mercador.ingestion.ConsultaPrecos;
import br.mercador.ingestion.PriceSourcePort;
import br.mercador.ingestion.ResultadoMapeamento;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Adapter de producao (ADR-005).
 *
 * <p>So existe como bean quando {@code mercador.fonte.preco-da-hora.habilitado}
 * for true. O padrao e false, e deve continuar assim ate haver autorizacao da
 * SEFAZ-BA (ADR-010).
 */
public class PrecoDaHoraAdapter implements PriceSourcePort {

    private static final Logger log = LoggerFactory.getLogger(PrecoDaHoraAdapter.class);

    private final PrecoDaHoraClient client;
    private final long intervaloEntreRequisicoesMs;
    private final PoliticaDeSaneamento politica;

    private long ultimaRequisicaoEm;

    public PrecoDaHoraAdapter(PrecoDaHoraClient client,
                              long intervaloEntreRequisicoesMs,
                              PoliticaDeSaneamento politica) {
        this.client = client;
        this.intervaloEntreRequisicoesMs = intervaloEntreRequisicoesMs;
        this.politica = java.util.Objects.requireNonNull(politica, "politica");
    }

    @Override
    public String nomeDaFonte() {
        return "preco-da-hora-ba";
    }

    @Override
    public ResultadoMapeamento buscar(ConsultaPrecos consulta) {
        respeitarIntervalo();
        RespostaPrecoDaHora resposta = client.consultar(consulta);
        ResultadoMapeamento resultado = PrecoDaHoraMapper.mapear(resposta, politica);

        if (resultado.recebidos() > 0 && resultado.taxaAproveitamento() < 0.5) {
            log.warn("Aproveitamento baixo em '{}' @ {},{}: {} de {} registros "
                            + "(sem gtin: {}, geo duvidosa: {}, incompletos: {}, "
                            + "desconto implausivel: {})",
                    consulta.termo(), consulta.latitude(), consulta.longitude(),
                    resultado.aproveitados(), resultado.recebidos(),
                    resultado.descartadosSemGtin(), resultado.descartadosGeoDuvidosa(),
                    resultado.descartadosIncompletos(),
                    resultado.descartadosDescontoImplausivel());
        }
        return resultado;
    }

    /**
     * Espaca as requisicoes.
     *
     * <p>Nao e so educacao com a fonte: uma rajada de milhares de requisicoes e
     * exatamente o que faz um servico publico bloquear o IP - e o que
     * transformaria um pedido de autorizacao em constrangimento.
     */
    private void respeitarIntervalo() {
        long agora = System.currentTimeMillis();
        long espera = intervaloEntreRequisicoesMs - (agora - ultimaRequisicaoEm);
        if (espera > 0) {
            try {
                Thread.sleep(espera);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Coleta interrompida", e);
            }
        }
        ultimaRequisicaoEm = System.currentTimeMillis();
    }
}
