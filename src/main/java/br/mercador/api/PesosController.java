package br.mercador.api;

import br.mercador.recommendation.domain.PesosPorBwm;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Resolve o BWM: respostas entram, pesos saem.
 *
 * <h2>Nada é guardado</h2>
 *
 * <p>Este é o único endpoint do sistema que não toca o banco. Não é
 * coincidência nem economia: guardar as respostas transformaria o uso do app em
 * coleta de dados com seres humanos, o que exige consentimento informado e, pela
 * Resolução CNS 510/2016, muito provavelmente parecer de Comitê de Ética em
 * Pesquisa. Enquanto isso não estiver resolvido, as respostas servem a quem
 * respondeu e morrem com a requisição — mesmo princípio do ADR-008 para a
 * localização, por uma razão diferente.
 *
 * <p>Consequência que convém declarar: <b>este endpoint não forma o painel.</b>
 * A camada 2 da metodologia de pesos (painel pelo uso do app) depende de
 * persistir vetores, e por isso ainda não existe. O que existe é
 * personalização: cada respondente recebe os próprios pesos.
 *
 * <h2>Por que no servidor</h2>
 *
 * <p>O solver poderia rodar no cliente, e isso pouparia uma ida à rede. Mas
 * seriam duas implementações do mesmo programa linear, livres para divergir, e
 * só uma delas está conferida contra referência independente (as 729
 * combinações da grade contra scipy/HiGHS, diferença máxima de 5e-13). Uma ida
 * à rede por elicitação é preço baixo por não ter duas versões do método.
 */
@RestController
@RequestMapping("/api/pesos/bwm")
public class PesosController {

    /**
     * Pesos a partir das comparações.
     *
     * <p>Respostas inconsistentes <b>não</b> são erro: inconsistência é
     * informação, e é o que o ξ mede. O que a resposta sinaliza, em
     * {@code mereceRevisao}, é o caso em que a contradição chega a inverter a
     * ordem declarada — aí o critério que o respondente chamou de mais
     * importante não é o mais pesado, e vale perguntar de novo.
     *
     * <p>Fora da escala 1–9, ou melhor igual a pior, é 400: aí não é
     * contradição, é resposta impossível.
     */
    @PostMapping
    public ResponseEntity<PesosBwmResponse> resolver(
            @Valid @RequestBody ComparacoesBwmRequest requisicao) {

        return ResponseEntity.ok(PesosBwmResponse.de(
                PesosPorBwm.resolver(requisicao.paraDominio())));
    }
}
