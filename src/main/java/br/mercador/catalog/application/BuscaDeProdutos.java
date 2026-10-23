package br.mercador.catalog.application;

import br.mercador.catalog.persistence.ProdutoEntity;
import br.mercador.catalog.persistence.ProdutoRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Resolve o texto livre que o usuario digita para produtos do catalogo.
 *
 * <p>E a porta de entrada do sistema: sem ela, montar uma lista de compras
 * exigiria digitar GTIN de treze digitos.
 */
@Service
public class BuscaDeProdutos {

    private final ProdutoRepository produtos;
    private final double limiarPadrao;
    private final int limitePadrao;

    public BuscaDeProdutos(ProdutoRepository produtos,
                           @Value("${mercador.catalogo.limiar-similaridade:0.55}") double limiarPadrao,
                           @Value("${mercador.catalogo.limite-resultados:20}") int limitePadrao) {
        this.produtos = produtos;
        this.limiarPadrao = limiarPadrao;
        this.limitePadrao = limitePadrao;
    }

    @Transactional(readOnly = true)
    public List<ProdutoEntity> porTermo(String termo, Double limiar, Integer limite) {
        String limpo = termo == null ? "" : termo.trim();
        if (limpo.length() < 2) {
            // Um caractere casa com quase tudo em trigrama e devolve o catalogo
            // inteiro embaralhado. Melhor nao responder do que responder lixo.
            return List.of();
        }
        return produtos.buscarPorSimilaridade(
                limpo,
                limiar == null ? limiarPadrao : limiar,
                limite == null ? limitePadrao : limite);
    }
}
