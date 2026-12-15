package app.controller;

import app.domain.Pet;
import app.domain.User;
import app.service.PetService;
import app.service.UserService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.List;

@RestController
@RequestMapping("/pets")
@SuppressWarnings("unused")
public class PetController {

    private final PetService petService;
    private final UserService userService;

    public PetController(PetService petService, UserService userService) {
        this.petService = petService;
        this.userService = userService;
    }

    @GetMapping
    public List<Pet> list(
            @RequestParam(required = false) String type,
            @RequestParam(required = false) Boolean vaccinated,
            Principal principal) {
        return petService.list(type, vaccinated, currentUser(principal));
    }

    @GetMapping("/{id}")
    public Pet get(@PathVariable String id, Principal principal) {
        return petService.get(id, currentUser(principal));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Pet create(@RequestBody Pet pet, Principal principal) {
        return petService.create(pet, currentUser(principal));
    }

    @PutMapping("/{id}")
    public Pet update(@PathVariable String id, @RequestBody Pet pet, Principal principal) {
        return petService.update(id, pet, currentUser(principal));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id, Principal principal) {
        petService.delete(id, currentUser(principal));
    }

    @PostMapping("/{id}/transfer")
    public Pet transferOwnership(
            @PathVariable String id,
            @RequestBody TransferRequest request,
            Principal principal) {
        String target = request != null && request.newOwnerUsername() != null
                ? request.newOwnerUsername()
                : (request != null ? request.newOwnerName() : null);
        return petService.transferOwnership(id, target, currentUser(principal));
    }

    private User currentUser(Principal principal) {
        return userService.getByUsername(principal.getName());
    }

    public record TransferRequest(String newOwnerUsername, String newOwnerName) {}
}
