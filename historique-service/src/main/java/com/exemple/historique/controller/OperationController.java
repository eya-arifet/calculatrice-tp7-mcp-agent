package com.exemple.historique.controller;

import com.exemple.calcul.grpc.CalculReponse;
import com.exemple.historique.client.CalculGrpcClient;
import com.exemple.historique.config.HistoriqueParams;
import com.exemple.historique.model.Operation;
import com.exemple.historique.service.OperationService;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/operations")
@RequiredArgsConstructor
public class OperationController {

    private final OperationService operationService;
    private final CalculGrpcClient calculGrpcClient;
    private final HistoriqueParams params;

    private static final List<String> OPERATEURS =
            List.of("somme", "soustraction", "produit", "division");

    // Demande le resultat a CALCUL-SERVICE via gRPC (instance choisie par tour de role)
    // et le range dans l'operation. Retourne une reponse d'erreur si le calcul
    // est impossible, null sinon.
    private ResponseEntity<Object> calculer(Operation op) {
        if (!OPERATEURS.contains(op.getOperateur())) {
            return ResponseEntity.badRequest()
                    .body(Map.of("erreur", "Operateur inconnu : " + op.getOperateur()));
        }
        try {
            CalculReponse reponse = calculGrpcClient.calculer(
                    op.getOperateur(), op.getA(), op.getB());
            op.setResultat(reponse.getResultat());
            return null;
        } catch (StatusRuntimeException e) {
            if (e.getStatus().getCode() == Status.Code.INVALID_ARGUMENT) {
                return ResponseEntity.badRequest()
                        .body(Map.of("erreur", e.getStatus().getDescription()));
            }
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("erreur", "calcul-service injoignable (gRPC "
                            + e.getStatus().getCode() + ")"));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("erreur", e.getMessage()));
        }
    }

    @PostMapping
    public ResponseEntity<Object> creer(@RequestBody Operation op) {
        // Refuse l'operation si l'historique a atteint la taille configuree
        if (operationService.findAll().size() >= params.getMaxOperations()) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("erreur", "Historique plein : "
                            + params.getMaxOperations() + " operations au maximum"));
        }

        ResponseEntity<Object> erreur = calculer(op);
        if (erreur != null) {
            return erreur;
        }
        Operation saved = operationService.save(op);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(saved.getId())
                .toUri();
        return ResponseEntity.created(location).body(saved);
    }

    @GetMapping
    public List<Operation> lister() {
        return operationService.findAll();
    }

    @GetMapping("/{id}")
    public ResponseEntity<Operation> lire(@PathVariable("id") int id) {
        Operation op = operationService.findById(id);
        if (op == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(op);
    }

    @PutMapping("/{id}")
    public ResponseEntity<Object> modifier(@PathVariable("id") int id,
                                           @RequestBody Operation op) {
        Operation existant = operationService.findById(id);
        if (existant == null) {
            return ResponseEntity.notFound().build();
        }
        op.setId(id);
        ResponseEntity<Object> erreur = calculer(op);
        if (erreur != null) {
            return erreur;
        }
        operationService.save(op);
        return ResponseEntity.ok(op);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> supprimer(@PathVariable("id") int id) {
        Operation op = operationService.findById(id);
        if (op == null) {
            return ResponseEntity.notFound().build();
        }
        operationService.deleteById(id);
        return ResponseEntity.noContent().build();
    }
}