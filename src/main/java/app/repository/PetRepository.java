package app.repository;

import app.domain.Pet;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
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

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Pet p JOIN FETCH p.owner WHERE p.id = :id")
    Optional<Pet> findByIdForUpdate(@Param("id") UUID id);

    @Override
    @NonNull
    @EntityGraph(attributePaths = {"owner"})
    List<Pet> findAll();

    @Modifying
    @Query("UPDATE Pet p SET p.owner = :owner WHERE p.owner IS NULL")
    void assignOwnerToOrphanPets(@Param("owner") app.domain.User owner);
}
