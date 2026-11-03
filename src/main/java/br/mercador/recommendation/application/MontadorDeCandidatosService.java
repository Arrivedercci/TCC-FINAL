package br.mercador.recommendation.application;

import br.mercador.basket.domain.ItemDaLista;
import br.mercador.merchant.persistence.MercadoProximo;
import br.mercador.merchant.persistence.MercadoProximoReader;
import br.mercador.pricing.persistence.PrecoVigenteReader;
import br.mercador.recommendation.RecomendacaoProperties;
import br.mercador.recommendation.domain.CandidatoMercado;
import br.mercador.recommendation.domain.DistanciaPort;
import br.mercador.recommendation.domain.MontadorDeCandidato;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * A ponte entre o banco e o motor de pontuacao.
 *
 * <p>Transforma "uma lista de compras e uma coordenada" em "mercados candidatos
 * com custo de cesta, distancia e completude" - que e a unica entrada que o
 * motor entende.
 *
 * <p>Sao tres consultas ao banco no total, independentemente do tamanho da
 * lista ou do numero de mercados. Montar isso item a item, ou mercado a
 * mercado, seria o N+1 classico.
 */
@Service
public class MontadorDeCandidatosService {

    private static final Logger log = LoggerFactory.getLogger(MontadorDeCandidatosService.class);

    private final MercadoProximoReader mercados;
    private final PrecoVigenteReader precos;
    private final DistanciaPort distancias;
    private final RecomendacaoProperties config;

    public MontadorDeCandidatosService(MercadoProximoReader mercados,
                                       PrecoVigenteReader precos,
                                       DistanciaPort distancias,
                                       RecomendacaoProperties config) {
        this.mercados = mercados;
        this.precos = precos;
        this.distancias = distancias;
        this.config = config;
    }

    public List<CandidatoMercado> montar(PedidoDeRecomendacao pedido) {
        double raioKm = pedido.raioKm() == null ? config.raioBuscaKmPadrao() : pedido.raioKm();
        int municipio = pedido.municipioIbge() == null
                ? config.municipioIbgePadrao() : pedido.municipioIbge();

        // 1. pre-filtro geografico (ADR-009, fase 1)
        List<MercadoProximo> proximos = mercados.buscar(
                pedido.latitude(), pedido.longitude(), raioKm, municipio, config.maxCandidatos());

        if (proximos.isEmpty()) {
            log.debug("Nenhum mercado em {} km de ({}, {}) no municipio {}",
                    raioKm, pedido.latitude(), pedido.longitude(), municipio);
            return List.of();
        }

        List<String> cnpjs = proximos.stream().map(MercadoProximo::cnpj).toList();
        List<Long> gtins = pedido.itens().stream().map(ItemDaLista::gtin).distinct().toList();

        // 2. precos vigentes e medianas, em duas consultas
        Map<String, Map<Long, BigDecimal>> precosPorMercado =
                precos.porMercado(gtins, cnpjs, config.idadeMaximaHoras());
        Map<Long, BigDecimal> medianas = precos.medianasRegionais(gtins);

        // 3. distancias em lote (ADR-009, fase 2 quando o OSRM estiver ligado)
        Map<String, Double> porCnpj = distancias.distanciasKm(
                pedido.latitude(), pedido.longitude(),
                proximos.stream()
                        .map(m -> new DistanciaPort.Destino(m.cnpj(), m.latitude(), m.longitude()))
                        .toList());

        return proximos.stream()
                .map(mercado -> MontadorDeCandidato.montar(
                        mercado.cnpj(),
                        mercado.nomeFantasia(),
                        mercado.bairro(),
                        distanciaDe(mercado, porCnpj),
                        pedido.itens(),
                        precosPorMercado.getOrDefault(mercado.cnpj(), Map.of()),
                        medianas))
                .toList();
    }

    /**
     * Distancia do provedor, com linha reta como ultimo recurso.
     *
     * <p>O fallback e aceitavel porque o pre-filtro por municipio ja removeu o
     * caso patologico (mercado do outro lado da baia). Ainda assim, um provedor
     * que falha muito significa ranking pior sem ninguem perceber - por isso o
     * aviso no log.
     */
    private double distanciaDe(MercadoProximo mercado, Map<String, Double> porCnpj) {
        Double rota = porCnpj.get(mercado.cnpj());
        if (rota != null) {
            return rota;
        }
        log.warn("Provedor '{}' nao resolveu o mercado {}; usando linha reta ({} km)",
                distancias.nome(), mercado.cnpj(), mercado.distanciaLinhaRetaKm());
        return mercado.distanciaLinhaRetaKm();
    }
}
