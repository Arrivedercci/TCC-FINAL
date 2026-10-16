package br.mercador.recommendation.application;

import br.mercador.merchant.persistence.BairroDeReferencia;
import br.mercador.merchant.persistence.BairroDeReferenciaReader;
import br.mercador.recommendation.RecomendacaoProperties;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * As origens que o usuário pode escolher em vez de entregar a localização.
 *
 * <p>Mora em {@code recommendation} e não em {@code merchant} porque a razão
 * de a lista existir é servir de origem a uma recomendação: é daqui que vêm o
 * município e a idade máxima do preço, e é esta a camada que conhece
 * {@link RecomendacaoProperties}. O pacote {@code merchant} continua sabendo
 * apenas consultar estabelecimentos, sem depender da configuração de
 * recomendação.
 */
@Service
public class OrigensDisponiveis {

    private final BairroDeReferenciaReader bairros;
    private final RecomendacaoProperties config;

    public OrigensDisponiveis(BairroDeReferenciaReader bairros,
                              RecomendacaoProperties config) {
        this.bairros = bairros;
        this.config = config;
    }

    public List<BairroDeReferencia> listar() {
        return bairros.buscar(config.municipioIbgePadrao(), config.idadeMaximaHoras());
    }
}
