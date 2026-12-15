package app.repository;

import app.domain.Pet;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.lang.NonNull;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PetRepository extends JpaRepository<Pet, UUID> {

    @EntityGraph(attributePaths = {"owner"})
    List<Pet> findByOwner_Id(UUID ownerId);

    @Override
    @NonNull
    @EntityGraph(attributePaths = {"owner"})
    Optional<Pet> findById(@NonNull UUID id);

    @Override
    @NonNull
    @EntityGraph(attributePaths = {"owner"})
    List<Pet> findAll();
}
