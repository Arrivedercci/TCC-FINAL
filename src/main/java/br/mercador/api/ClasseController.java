package br.mercador.api;

import br.mercador.catalog.persistence.CatalogoReader;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Catalogo de classes de produto (ADR-013 5).
 *
 * <p>Existe para o app poder mostrar "Leite UHT integral 1 L · 4 marcas" e
 * abrir a folha com os membros desmarcaveis. Sem ele o cliente nao tem como
 * saber quais marcas uma classe aceita, e a restricao por marca — que e a
 * mitigacao da ressalva registrada na ADR-013 10 — nao existiria na interface.
 */
@RestController
@RequestMapping("/api/classes")
public class ClasseController {

    private final CatalogoReader catalogo;

    public ClasseController(CatalogoReader catalogo) {
        this.catalogo = catalogo;
    }

    /**
     * @param termo filtro por rotulo ou slug. Ausente devolve todas as classes
     *              que tem ao menos uma marca com preco na base — sao dez no
     *              catalogo, e paginar dez linhas seria cerimonia sem ganho.
     *              Classe sem membro fica fora: ver
     *              {@link CatalogoReader#buscar(String)}.
     */
    @GetMapping
    public ResponseEntity<List<ClasseResponse>> listar(
            @RequestParam(required = false) String termo) {
        return ResponseEntity.ok(catalogo.buscar(termo).stream()
                .map(ClasseResponse::de)
                .toList());
    }
}
