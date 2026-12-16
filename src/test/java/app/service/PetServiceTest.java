package app.service;

import app.domain.Appointment;
import app.domain.AppointmentStatus;
import app.domain.Pet;
import app.domain.PetType;
import app.domain.Role;
import app.domain.User;
import app.exception.BadRequestException;
import app.exception.ConflictException;
import app.exception.ForbiddenException;
import app.exception.NotFoundException;
import app.repository.AppointmentRepository;
import app.repository.InMemoryAppointmentRepository;
import app.repository.InMemoryPetRepository;
import app.repository.InMemoryUserRepository;
import app.repository.PetRepository;
import app.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Unit tests for PetService (POJO without Spring Context)")
class PetServiceTest {

    private AppointmentRepository appointmentRepository;
    private PetService petService;
    private User owner;
    private User otherUser;
    private User sergey;
    private User admin;

    @BeforeEach
    void setUp() {
        PetRepository petRepository = InMemoryPetRepository.create();
        appointmentRepository = InMemoryAppointmentRepository.create();
        UserRepository userRepository = InMemoryUserRepository.create();
        petService = new PetService(petRepository, appointmentRepository, userRepository);

        owner = userRepository.save(new User(null, "ivan", "hash", Role.USER));
        otherUser = userRepository.save(new User(null, "petr", "hash", Role.USER));
        sergey = userRepository.save(new User(null, "Sergey", "hash", Role.USER));
        admin = userRepository.save(new User(null, "admin", "hash", Role.ADMIN));
    }

    @Test
    @DisplayName("create() should successfully save pet and assign an ID and owner")
    void shouldCreatePetSuccessfully() {
        Pet pet = new Pet(null, "Barsik", PetType.CAT, "Ivan", false);
        Pet created = petService.create(pet, owner);

        assertNotNull(created.getId());
        assertEquals("Barsik", created.getName());
        assertEquals(PetType.CAT, created.getType());
        assertEquals("Ivan", created.getOwnerName());
        assertEquals(owner.getId(), created.getOwner().getId());
        assertFalse(created.isVaccinated());

        Pet fromRepo = petService.get(created.getId().toString(), owner);
        assertEquals("Barsik", fromRepo.getName());
    }

    @Test
    @DisplayName("create() should throw BadRequestException when pet is null")
    void shouldThrowWhenPetIsNull() {
        BadRequestException ex = assertThrows(BadRequestException.class, () -> petService.create(null, owner));
        assertEquals("Pet data must not be null", ex.getMessage());
    }

    @Test
    @DisplayName("create() should throw BadRequestException when name is blank or null")
    void shouldThrowWhenNameIsBlank() {
        Pet nullName = new Pet(null, null, PetType.CAT, "Ivan", false);
        assertThrows(BadRequestException.class, () -> petService.create(nullName, owner));

        Pet emptyName = new Pet(null, "   ", PetType.CAT, "Ivan", false);
        assertThrows(BadRequestException.class, () -> petService.create(emptyName, owner));
    }

    @Test
    @DisplayName("create() should throw BadRequestException when type is null")
    void shouldThrowWhenTypeIsNull() {
        Pet noType = new Pet(null, "Barsik", null, "Ivan", false);
        assertThrows(BadRequestException.class, () -> petService.create(noType, owner));
    }

    @Test
    @DisplayName("create() should throw BadRequestException when ownerName is blank or null")
    void shouldThrowWhenOwnerNameIsBlank() {
        Pet nullOwner = new Pet(null, "Barsik", PetType.CAT, null, false);
        assertThrows(BadRequestException.class, () -> petService.create(nullOwner, owner));

        Pet blankOwner = new Pet(null, "Barsik", PetType.CAT, "   ", false);
        assertThrows(BadRequestException.class, () -> petService.create(blankOwner, owner));

        Pet longName = new Pet(null, "a".repeat(256), PetType.CAT, "Ivan", false);
        assertThrows(BadRequestException.class, () -> petService.create(longName, owner));
    }

    @Test
    @DisplayName("get() should return pet when exists and throw NotFoundException when absent")
    void shouldGetPetOrThrowNotFound() {
        Pet created = petService.create(new Pet(null, "Rex", PetType.DOG, "Oleg", true), owner);
        Pet found = petService.get(created.getId().toString(), owner);
        assertEquals("Rex", found.getName());

        assertThrows(NotFoundException.class, () -> petService.get(UUID.randomUUID().toString(), owner));
    }

    @Test
    @DisplayName("list() should filter pets by type, vaccinated and owner visibility")
    void shouldListPetsWithFilters() {
        petService.create(new Pet(null, "Barsik", PetType.CAT, "Ivan", false), owner);
        petService.create(new Pet(null, "Murka", PetType.CAT, "Anna", true), owner);
        petService.create(new Pet(null, "Rex", PetType.DOG, "Oleg", true), owner);
        petService.create(new Pet(null, "Bobik", PetType.DOG, "Petr", false), otherUser);

        assertEquals(3, petService.list(null, null, owner).size());
        assertEquals(1, petService.list(null, null, otherUser).size());
        assertEquals(4, petService.list(null, null, admin).size());

        List<Pet> cats = petService.list("CAT", null, owner);
        assertEquals(2, cats.size());
        assertTrue(cats.stream().allMatch(p -> p.getType() == PetType.CAT));

        List<Pet> vaccinated = petService.list(null, true, admin);
        assertEquals(2, vaccinated.size());
        assertTrue(vaccinated.stream().allMatch(Pet::isVaccinated));

        List<Pet> vaccinatedDogs = petService.list("dog", true, owner);
        assertEquals(1, vaccinatedDogs.size());
        assertEquals("Rex", vaccinatedDogs.getFirst().getName());
    }

    @Test
    @DisplayName("update() should update existing pet fields")
    void shouldUpdateExistingPet() {
        Pet created = petService.create(new Pet(null, "Rex", PetType.DOG, "Oleg", false), owner);

        Pet updatedData = new Pet(null, "Rex Senior", PetType.DOG, "Oleg", true);
        Pet updated = petService.update(created.getId().toString(), updatedData, owner);

        assertEquals(created.getId(), updated.getId());
        assertEquals("Rex Senior", updated.getName());
        assertTrue(updated.isVaccinated());

        Pet reloaded = petService.get(created.getId().toString(), owner);
        assertEquals("Rex Senior", reloaded.getName());
        assertTrue(reloaded.isVaccinated());
    }

    @Test
    @DisplayName("update() should throw NotFoundException when pet does not exist")
    void shouldThrowNotFoundOnUpdateMissingPet() {
        Pet updateData = new Pet(null, "Ghost", PetType.CAT, "Unknown", false);
        assertThrows(NotFoundException.class, () -> petService.update(UUID.randomUUID().toString(), updateData, owner));
    }

    @Test
    @DisplayName("update() should prevent bypassing dog vaccination rule when dog has scheduled appointments")
    void shouldPreventUnvaccinatingDogWithScheduledAppointments() {
        Pet dog = petService.create(new Pet(null, "Rex", PetType.DOG, "Oleg", true), owner);

        Appointment scheduled = new Appointment(null, dog, "Dr. House",
                LocalDateTime.now().plusDays(1), 30, AppointmentStatus.SCHEDULED);
        appointmentRepository.save(scheduled);

        Pet attemptToUnvaccinate = new Pet(null, "Rex", PetType.DOG, "Oleg", false);
        ConflictException ex = assertThrows(ConflictException.class,
                () -> petService.update(dog.getId().toString(), attemptToUnvaccinate, owner));
        assertEquals("Dog with scheduled appointments must remain vaccinated", ex.getMessage());

        Pet attemptToChangeToUnvaccinatedCatToDog = petService.create(new Pet(null, "Tom", PetType.CAT, "Anna", false), owner);
        Appointment catAppointment = new Appointment(null, attemptToChangeToUnvaccinatedCatToDog, "Dr. House",
                LocalDateTime.now().plusDays(2), 30, AppointmentStatus.SCHEDULED);
        appointmentRepository.save(catAppointment);

        Pet changeCatToUnvaccinatedDog = new Pet(null, "Tom", PetType.DOG, "Anna", false);
        assertThrows(ConflictException.class,
                () -> petService.update(attemptToChangeToUnvaccinatedCatToDog.getId().toString(), changeCatToUnvaccinatedDog, owner));
    }

    @Test
    @DisplayName("update() should allow updating pet without scheduled appointments even to unvaccinated dog")
    void shouldAllowUpdatingPetWithoutScheduledAppointments() {
        Pet dog = petService.create(new Pet(null, "Rex", PetType.DOG, "Oleg", true), owner);

        Pet unvaccinate = new Pet(null, "Rex", PetType.DOG, "Oleg", false);
        Pet result = petService.update(dog.getId().toString(), unvaccinate, owner);
        assertFalse(result.isVaccinated());
    }

    @Test
    @DisplayName("delete() should remove pet when there are no appointments")
    void shouldDeletePetSuccessfully() {
        Pet created = petService.create(new Pet(null, "Barsik", PetType.CAT, "Ivan", false), owner);
        String petId = created.getId().toString();

        petService.delete(petId, owner);

        assertThrows(NotFoundException.class, () -> petService.get(petId, owner));
    }

    @Test
    @DisplayName("delete() should throw NotFoundException if pet does not exist")
    void shouldThrowNotFoundOnDeleteMissingPet() {
        assertThrows(NotFoundException.class, () -> petService.delete(UUID.randomUUID().toString(), owner));
    }

    @Test
    @DisplayName("delete() should throw ConflictException if pet has SCHEDULED appointments")
    void shouldThrowConflictWhenDeletingPetWithScheduledAppointments() {
        Pet pet = petService.create(new Pet(null, "Rex", PetType.DOG, "Oleg", true), owner);

        Appointment scheduled = new Appointment(null, pet, "Dr. House",
                LocalDateTime.now().plusDays(1), 30, AppointmentStatus.SCHEDULED);
        appointmentRepository.save(scheduled);

        ConflictException ex = assertThrows(ConflictException.class, () -> petService.delete(pet.getId().toString(), owner));
        assertEquals("Cannot delete pet with scheduled appointments", ex.getMessage());

        assertNotNull(petService.get(pet.getId().toString(), owner));
    }

    @Test
    @DisplayName("delete() should cascade delete historical (COMPLETED/CANCELLED) appointments to avoid orphan records")
    void shouldCascadeDeleteHistoricalAppointmentsWhenPetIsDeleted() {
        Pet pet = petService.create(new Pet(null, "Murka", PetType.CAT, "Anna", true), owner);

        Appointment completed = new Appointment(null, pet, "Dr. House",
                LocalDateTime.now().minusDays(1), 30, AppointmentStatus.COMPLETED);
        Appointment cancelled = new Appointment(null, pet, "Dr. House",
                LocalDateTime.now().plusDays(2), 30, AppointmentStatus.CANCELLED);
        Appointment savedCompleted = appointmentRepository.save(completed);
        Appointment savedCancelled = appointmentRepository.save(cancelled);

        petService.delete(pet.getId().toString(), owner);

        assertThrows(NotFoundException.class, () -> petService.get(pet.getId().toString(), owner));
        assertTrue(appointmentRepository.findById(savedCompleted.getId()).isEmpty());
        assertTrue(appointmentRepository.findById(savedCancelled.getId()).isEmpty());
    }

    @Test
    @DisplayName("transferOwnership() should update pet owner and cancel scheduled appointments with note")
    void shouldTransferOwnershipAndCancelScheduledAppointments() {
        Pet pet = petService.create(new Pet(null, "Barsik", PetType.CAT, "Ivan", true), owner);

        Appointment scheduled1 = appointmentRepository.save(new Appointment(null, pet, "Dr. House",
                LocalDateTime.now().plusDays(1), 30, AppointmentStatus.SCHEDULED));
        Appointment scheduled2 = appointmentRepository.save(new Appointment(null, pet, "Dr. Watson",
                LocalDateTime.now().plusDays(2), 30, AppointmentStatus.SCHEDULED));
        Appointment completed = appointmentRepository.save(new Appointment(null, pet, "Dr. House",
                LocalDateTime.now().minusDays(1), 30, AppointmentStatus.COMPLETED));

        Pet transferred = petService.transferOwnership(pet.getId().toString(), "Sergey", owner);

        assertEquals("Sergey", transferred.getOwnerName());
        assertEquals(sergey.getId(), transferred.getOwner().getId());
        assertEquals("Sergey", petService.get(pet.getId().toString(), sergey).getOwnerName());
        assertThrows(ForbiddenException.class, () -> petService.get(pet.getId().toString(), owner));

        Appointment updated1 = appointmentRepository.findById(scheduled1.getId()).orElseThrow();
        assertEquals(AppointmentStatus.CANCELLED, updated1.getStatus());
        assertTrue(updated1.getNotes().contains("Sergey"));

        Appointment updated2 = appointmentRepository.findById(scheduled2.getId()).orElseThrow();
        assertEquals(AppointmentStatus.CANCELLED, updated2.getStatus());
        assertTrue(updated2.getNotes().contains("Sergey"));

        Appointment remainingCompleted = appointmentRepository.findById(completed.getId()).orElseThrow();
        assertEquals(AppointmentStatus.COMPLETED, remainingCompleted.getStatus());
    }

    @Test
    @DisplayName("transferOwnership() should throw BadRequestException when new owner is blank")
    void shouldThrowWhenNewOwnerIsBlank() {
        Pet pet = petService.create(new Pet(null, "Barsik", PetType.CAT, "Ivan", true), owner);

        assertThrows(BadRequestException.class,
                () -> petService.transferOwnership(pet.getId().toString(), null, owner));
        assertThrows(BadRequestException.class,
                () -> petService.transferOwnership(pet.getId().toString(), "   ", owner));
    }

    @Test
    @DisplayName("transferOwnership() should throw NotFoundException when target user does not exist")
    void shouldThrowNotFoundWhenTargetUserMissing() {
        Pet pet = petService.create(new Pet(null, "Barsik", PetType.CAT, "Ivan", true), owner);

        assertThrows(NotFoundException.class,
                () -> petService.transferOwnership(pet.getId().toString(), "non_existent_user", owner));
    }

    @Test
    @DisplayName("access control should deny non-owner USER and allow ADMIN")
    void shouldEnforceOwnershipAndAdminAccess() {
        Pet pet = petService.create(new Pet(null, "Barsik", PetType.CAT, "Ivan", true), owner);
        String petId = pet.getId().toString();

        assertThrows(ForbiddenException.class, () -> petService.get(petId, otherUser));
        assertThrows(ForbiddenException.class, () -> petService.update(petId, new Pet(null, "Hack", PetType.CAT, "Petr", false), otherUser));
        assertThrows(ForbiddenException.class, () -> petService.delete(petId, otherUser));
        assertThrows(ForbiddenException.class, () -> petService.transferOwnership(petId, "Sergey", otherUser));

        assertEquals("Barsik", petService.get(petId, admin).getName());
        Pet updatedByAdmin = petService.update(petId, new Pet(null, "BarsikAdmin", PetType.CAT, "Ivan", true), admin);
        assertEquals("BarsikAdmin", updatedByAdmin.getName());
    }
}
