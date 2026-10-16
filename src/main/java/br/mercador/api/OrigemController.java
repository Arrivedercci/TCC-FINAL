package br.mercador.api;

import br.mercador.recommendation.application.OrigensDisponiveis;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/origens")
public class OrigemController {

    private final OrigensDisponiveis origens;

    public OrigemController(OrigensDisponiveis origens) {
        this.origens = origens;
    }

    /**
     * Pontos de partida que o usuário pode escolher sem dar a localização.
     *
     * <p>Sem parâmetros: o município e a idade máxima do preço são
     * configuração do servidor, não escolha do cliente — oferecer um bairro
     * fora da área coberta seria oferecer um ranking vazio.
     *
     * <p>Devolve 200 com lista vazia quando a base não tem preço vigente,
     * mesmo critério do {@link ProdutoController}: "não há nada agora" é
     * resposta válida, não erro.
     */
    @GetMapping
    public ResponseEntity<List<OrigemResponse>> listar() {
        return ResponseEntity.ok(origens.listar().stream()
                .map(OrigemResponse::de)
                .toList());
    }
}
