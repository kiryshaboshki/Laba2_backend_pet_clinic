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
import app.repository.PetRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Unit tests for AppointmentService - Creation and Validation")
class AppointmentServiceTest {

    private AppointmentService appointmentService;

    private Pet vaccinatedDog;
    private Pet unvaccinatedDog;
    private Pet unvaccinatedCat;
    private Pet otherUserCat;
    private User owner;
    private User otherUser;
    private User admin;

    @BeforeEach
    void setUp() {
        AppointmentRepository appointmentRepository = InMemoryAppointmentRepository.create();
        PetRepository petRepository = InMemoryPetRepository.create();
        appointmentService = new AppointmentService(appointmentRepository, petRepository);

        owner = new User(UUID.randomUUID(), "ivan", "hash", Role.USER);
        otherUser = new User(UUID.randomUUID(), "petr", "hash", Role.USER);
        admin = new User(UUID.randomUUID(), "admin", "hash", Role.ADMIN);

        vaccinatedDog = petRepository.save(new Pet(null, "Rex", PetType.DOG, "Oleg", true, owner));
        unvaccinatedDog = petRepository.save(new Pet(null, "Bobik", PetType.DOG, "Petr", false, owner));
        unvaccinatedCat = petRepository.save(new Pet(null, "Barsik", PetType.CAT, "Ivan", false, owner));
        otherUserCat = petRepository.save(new Pet(null, "Murka", PetType.CAT, "Petr", true, otherUser));
    }

    @Test
    @DisplayName("create() should successfully schedule appointment for vaccinated dog")
    void shouldCreateAppointmentForVaccinatedDog() {
        LocalDateTime futureTime = LocalDateTime.now().plusDays(1).withHour(10).withMinute(0).withSecond(0).withNano(0);
        Appointment appointment = new Appointment(null, vaccinatedDog, "Dr. Aibolit", futureTime, 30, null);

        Appointment created = appointmentService.create(appointment, owner);

        assertNotNull(created.getId());
        assertEquals(vaccinatedDog.getId(), created.getPet().getId());
        assertEquals("Dr. Aibolit", created.getVetName());
        assertEquals(futureTime, created.getDateTime());
        assertEquals(30, created.getDurationMinutes());
        assertEquals(AppointmentStatus.SCHEDULED, created.getStatus());
    }

    @Test
    @DisplayName("create() should successfully schedule appointment for unvaccinated cat")
    void shouldCreateAppointmentForUnvaccinatedCat() {
        LocalDateTime futureTime = LocalDateTime.now().plusDays(1).withHour(11).withMinute(0).withSecond(0).withNano(0);
        Appointment appointment = new Appointment(null, unvaccinatedCat, "Dr. Aibolit", futureTime, 45, null);

        Appointment created = appointmentService.create(appointment, owner);

        assertNotNull(created.getId());
        assertEquals(AppointmentStatus.SCHEDULED, created.getStatus());
        assertEquals(unvaccinatedCat.getId(), created.getPet().getId());
    }

    @Test
    @DisplayName("create() should throw ConflictException for unvaccinated dog")
    void shouldThrowConflictForUnvaccinatedDog() {
        LocalDateTime futureTime = LocalDateTime.now().plusDays(1).withHour(12).withMinute(0);
        Appointment appointment = new Appointment(null, unvaccinatedDog, "Dr. Aibolit", futureTime, 30, null);

        ConflictException ex = assertThrows(ConflictException.class, () -> appointmentService.create(appointment, owner));
        assertEquals("Dog must be vaccinated before appointment", ex.getMessage());
    }

    @Test
    @DisplayName("create() should throw NotFoundException when pet does not exist")
    void shouldThrowNotFoundForNonExistingPet() {
        LocalDateTime futureTime = LocalDateTime.now().plusDays(1).withHour(12).withMinute(0);
        Pet nonExistentPet = new Pet();
        nonExistentPet.setId(UUID.randomUUID());
        Appointment appointment = new Appointment(null, nonExistentPet, "Dr. Aibolit", futureTime, 30, null);

        NotFoundException ex = assertThrows(NotFoundException.class, () -> appointmentService.create(appointment, owner));
        assertTrue(ex.getMessage().contains("Pet not found"));
    }

    @Test
    @DisplayName("create() should throw BadRequestException when appointment is null")
    void shouldThrowWhenAppointmentIsNull() {
        BadRequestException ex = assertThrows(BadRequestException.class, () -> appointmentService.create(null, owner));
        assertEquals("Appointment data must not be null", ex.getMessage());
    }

    @Test
    @DisplayName("create() should throw BadRequestException when vetName is blank or null")
    void shouldThrowWhenVetNameIsBlank() {
        LocalDateTime futureTime = LocalDateTime.now().plusDays(1).withHour(10).withMinute(0);

        Appointment nullVet = new Appointment(null, vaccinatedDog, null, futureTime, 30, null);
        assertThrows(BadRequestException.class, () -> appointmentService.create(nullVet, owner));

        Appointment blankVet = new Appointment(null, vaccinatedDog, "   ", futureTime, 30, null);
        assertThrows(BadRequestException.class, () -> appointmentService.create(blankVet, owner));
    }

    @Test
    @DisplayName("create() should throw BadRequestException when pet is null or has null id")
    void shouldThrowWhenPetIsInvalid() {
        LocalDateTime futureTime = LocalDateTime.now().plusDays(1).withHour(10).withMinute(0);

        Appointment nullPet = new Appointment(null, null, "Dr. Aibolit", futureTime, 30, null);
        assertThrows(BadRequestException.class, () -> appointmentService.create(nullPet, owner));

        Pet petWithoutId = new Pet(null, "Rex", PetType.DOG, "Oleg", true);
        Appointment petNoId = new Appointment(null, petWithoutId, "Dr. Aibolit", futureTime, 30, null);
        assertThrows(BadRequestException.class, () -> appointmentService.create(petNoId, owner));
    }

    @Test
    @DisplayName("create() should throw BadRequestException when date is null or in the past")
    void shouldThrowWhenDateTimeIsInPastOrNull() {
        Appointment nullDate = new Appointment(null, vaccinatedDog, "Dr. Aibolit", null, 30, null);
        assertThrows(BadRequestException.class, () -> appointmentService.create(nullDate, owner));

        LocalDateTime pastTime = LocalDateTime.now().minusHours(2);
        Appointment pastAppointment = new Appointment(null, vaccinatedDog, "Dr. Aibolit", pastTime, 30, null);
        BadRequestException ex = assertThrows(BadRequestException.class, () -> appointmentService.create(pastAppointment, owner));
        assertEquals("Appointment date must be in the future", ex.getMessage());
    }

    @Test
    @DisplayName("create() should throw BadRequestException when duration is 0 or negative")
    void shouldThrowWhenDurationIsNotPositive() {
        LocalDateTime futureTime = LocalDateTime.now().plusDays(1).withHour(10).withMinute(0);

        Appointment zeroDuration = new Appointment(null, vaccinatedDog, "Dr. Aibolit", futureTime, 0, null);
        assertThrows(BadRequestException.class, () -> appointmentService.create(zeroDuration, owner));

        Appointment negativeDuration = new Appointment(null, vaccinatedDog, "Dr. Aibolit", futureTime, -15, null);
        assertThrows(BadRequestException.class, () -> appointmentService.create(negativeDuration, owner));
    }

    @Test
    @DisplayName("get() should return appointment by id or throw NotFoundException")
    void shouldGetAppointmentOrThrowNotFound() {
        LocalDateTime futureTime = LocalDateTime.now().plusDays(1).withHour(10).withMinute(0);
        Appointment created = appointmentService.create(
                new Appointment(null, vaccinatedDog, "Dr. Aibolit", futureTime, 30, null), owner);

        Appointment found = appointmentService.get(created.getId().toString(), owner);
        assertEquals(created.getId(), found.getId());
        assertEquals("Dr. Aibolit", found.getVetName());

        assertThrows(NotFoundException.class, () -> appointmentService.get(UUID.randomUUID().toString(), owner));
    }

    @Test
    @DisplayName("list() should filter appointments by vetName, status or return all")
    void shouldListAppointmentsWithFilters() {
        LocalDateTime t1 = LocalDateTime.now().plusDays(1).withHour(10).withMinute(0);
        LocalDateTime t2 = LocalDateTime.now().plusDays(1).withHour(11).withMinute(0);
        LocalDateTime t3 = LocalDateTime.now().plusDays(1).withHour(12).withMinute(0);

        appointmentService.create(new Appointment(null, vaccinatedDog, "Dr. House", t1, 30, null), owner);
        appointmentService.create(new Appointment(null, unvaccinatedCat, "Dr. House", t2, 30, null), owner);
        appointmentService.create(new Appointment(null, vaccinatedDog, "Dr. Watson", t3, 30, null), owner);

        assertEquals(3, appointmentService.list(null, null, owner).size());

        List<Appointment> houseAppts = appointmentService.list("dr. house", null, owner);
        assertEquals(2, houseAppts.size());

        List<Appointment> scheduled = appointmentService.list(null, AppointmentStatus.SCHEDULED, owner);
        assertEquals(3, scheduled.size());

        List<Appointment> watsonScheduled = appointmentService.list("Dr. Watson", AppointmentStatus.SCHEDULED, owner);
        assertEquals(1, watsonScheduled.size());
        assertEquals("Dr. Watson", watsonScheduled.getFirst().getVetName());
    }

    @Test
    @DisplayName("create() should throw ConflictException when booking during existing appointment (Professor's case: 10:00-11:00 and 10:30-11:00)")
    void shouldThrowConflictWhenBookingInsideExistingInterval() {
        LocalDateTime baseTime = LocalDateTime.now().plusDays(2).withHour(10).withMinute(0).withSecond(0).withNano(0);
        // Dr. House booked 10:00 - 11:00 (60 min)
        appointmentService.create(new Appointment(null, vaccinatedDog, "Dr. House", baseTime, 60, null), owner);

        // Attempt to book Dr. House at 10:30 for 30 min (ends at 11:00)
        LocalDateTime overlapTime = baseTime.plusMinutes(30);
        Appointment overlapping = new Appointment(null, unvaccinatedCat, "Dr. House", overlapTime, 30, null);

        ConflictException ex = assertThrows(ConflictException.class, () -> appointmentService.create(overlapping, owner));
        assertEquals("Vet is already booked at this time", ex.getMessage());
    }

    @Test
    @DisplayName("create() should throw ConflictException when new appointment starts before and ends inside existing")
    void shouldThrowConflictWhenStartingBeforeAndEndingInside() {
        LocalDateTime baseTime = LocalDateTime.now().plusDays(2).withHour(12).withMinute(0).withSecond(0).withNano(0);
        // Existing: 12:00 - 13:00 (60 min)
        appointmentService.create(new Appointment(null, vaccinatedDog, "Dr. House", baseTime, 60, null), owner);

        // New: 11:30 - 12:15 (ends at 12:15, inside 12:00-13:00)
        LocalDateTime earlyStart = baseTime.minusMinutes(30);
        Appointment overlapping = new Appointment(null, unvaccinatedCat, "Dr. House", earlyStart, 45, null);

        ConflictException ex = assertThrows(ConflictException.class, () -> appointmentService.create(overlapping, owner));
        assertEquals("Vet is already booked at this time", ex.getMessage());
    }

    @Test
    @DisplayName("create() should throw ConflictException when new appointment starts inside and ends after existing")
    void shouldThrowConflictWhenStartingInsideAndEndingAfter() {
        LocalDateTime baseTime = LocalDateTime.now().plusDays(2).withHour(14).withMinute(0).withSecond(0).withNano(0);
        // Existing: 14:00 - 15:00 (60 min)
        appointmentService.create(new Appointment(null, vaccinatedDog, "Dr. House", baseTime, 60, null), owner);

        // New: 14:45 - 15:30 (starts at 14:45, inside 14:00-15:00)
        LocalDateTime startInside = baseTime.plusMinutes(45);
        Appointment overlapping = new Appointment(null, unvaccinatedCat, "Dr. House", startInside, 45, null);

        ConflictException ex = assertThrows(ConflictException.class, () -> appointmentService.create(overlapping, owner));
        assertEquals("Vet is already booked at this time", ex.getMessage());
    }

    @Test
    @DisplayName("create() should throw ConflictException when new appointment completely envelops existing appointment")
    void shouldThrowConflictWhenEnvelopingExistingAppointment() {
        LocalDateTime baseTime = LocalDateTime.now().plusDays(2).withHour(16).withMinute(0).withSecond(0).withNano(0);
        // Existing: 16:15 - 16:45 (30 min)
        appointmentService.create(new Appointment(null, vaccinatedDog, "Dr. House", baseTime.plusMinutes(15), 30, null), owner);

        // New: 16:00 - 17:00 (60 min, envelops 16:15-16:45)
        Appointment enveloping = new Appointment(null, unvaccinatedCat, "Dr. House", baseTime, 60, null);

        ConflictException ex = assertThrows(ConflictException.class, () -> appointmentService.create(enveloping, owner));
        assertEquals("Vet is already booked at this time", ex.getMessage());
    }

    @Test
    @DisplayName("create() should throw ConflictException on 1-minute overlap boundary")
    void shouldThrowConflictOnOneMinuteOverlap() {
        LocalDateTime baseTime = LocalDateTime.now().plusDays(2).withHour(18).withMinute(0).withSecond(0).withNano(0);
        // Existing: 18:00 - 19:00 (60 min)
        appointmentService.create(new Appointment(null, vaccinatedDog, "Dr. House", baseTime, 60, null), owner);

        // New starts at 18:59 for 30 min (overlaps by 1 minute with 18:00-19:00)
        Appointment overlapOneMin = new Appointment(null, unvaccinatedCat, "Dr. House", baseTime.plusMinutes(59), 30, null);

        ConflictException ex = assertThrows(ConflictException.class, () -> appointmentService.create(overlapOneMin, owner));
        assertEquals("Vet is already booked at this time", ex.getMessage());
    }

    @Test
    @DisplayName("create() should succeed for back-to-back appointments (0-minute gap)")
    void shouldSucceedForBackToBackAppointments() {
        LocalDateTime baseTime = LocalDateTime.now().plusDays(3).withHour(10).withMinute(0).withSecond(0).withNano(0);
        // Appointment 1: 10:00 - 10:30 (30 min)
        Appointment a1 = appointmentService.create(new Appointment(null, vaccinatedDog, "Dr. House", baseTime, 30, null), owner);
        assertNotNull(a1.getId());

        // Appointment 2: 10:30 - 11:00 (exactly at the end of Appointment 1)
        Appointment a2 = appointmentService.create(new Appointment(null, unvaccinatedCat, "Dr. House", baseTime.plusMinutes(30), 30, null), owner);
        assertNotNull(a2.getId());

        // Appointment 3: 09:30 - 10:00 (ends exactly at the start of Appointment 1)
        Appointment a3 = appointmentService.create(new Appointment(null, vaccinatedDog, "Dr. House", baseTime.minusMinutes(30), 30, null), owner);
        assertNotNull(a3.getId());
    }

    @Test
    @DisplayName("create() should succeed for overlapping time if vet is different")
    void shouldSucceedForDifferentVetsAtSameTime() {
        LocalDateTime baseTime = LocalDateTime.now().plusDays(3).withHour(14).withMinute(0).withSecond(0).withNano(0);
        // Dr. House: 14:00 - 15:00
        Appointment house = appointmentService.create(new Appointment(null, vaccinatedDog, "Dr. House", baseTime, 60, null), owner);
        assertNotNull(house.getId());

        // Dr. Watson: 14:00 - 15:00 (same time, different doctor)
        Appointment watson = appointmentService.create(new Appointment(null, unvaccinatedCat, "Dr. Watson", baseTime, 60, null), owner);
        assertNotNull(watson.getId());
    }

    @Test
    @DisplayName("create() should check vetName case-insensitively for overlaps")
    void shouldCheckVetNameCaseInsensitivelyForOverlap() {
        LocalDateTime baseTime = LocalDateTime.now().plusDays(3).withHour(16).withMinute(0).withSecond(0).withNano(0);
        // Booked with "dr. dolittle"
        appointmentService.create(new Appointment(null, vaccinatedDog, "dr. dolittle", baseTime, 45, null), owner);

        // Overlapping booked with "DR. DOLITTLE"
        Appointment overlap = new Appointment(null, unvaccinatedCat, "DR. DOLITTLE", baseTime.plusMinutes(15), 30, null);

        assertThrows(ConflictException.class, () -> appointmentService.create(overlap, owner));
    }

    @Test
    @DisplayName("complete() should change status from SCHEDULED to COMPLETED")
    void shouldCompleteScheduledAppointment() {
        LocalDateTime baseTime = LocalDateTime.now().plusDays(1).withHour(10).withMinute(0);
        Appointment created = appointmentService.create(
                new Appointment(null, vaccinatedDog, "Dr. House", baseTime, 30, null), owner);

        Appointment completed = appointmentService.complete(created.getId().toString(), admin);
        assertEquals(AppointmentStatus.COMPLETED, completed.getStatus());

        Appointment reloaded = appointmentService.get(created.getId().toString(), owner);
        assertEquals(AppointmentStatus.COMPLETED, reloaded.getStatus());
    }

    @Test
    @DisplayName("complete() should throw ConflictException when appointment is already COMPLETED or CANCELLED")
    void shouldThrowConflictWhenCompletingNonScheduledAppointment() {
        LocalDateTime baseTime = LocalDateTime.now().plusDays(1).withHour(10).withMinute(0);
        Appointment created = appointmentService.create(
                new Appointment(null, vaccinatedDog, "Dr. House", baseTime, 30, null), owner);

        appointmentService.complete(created.getId().toString(), admin);

        // Repeat complete
        assertThrows(ConflictException.class, () -> appointmentService.complete(created.getId().toString(), admin));

        // Complete cancelled
        Appointment a2 = appointmentService.create(
                new Appointment(null, unvaccinatedCat, "Dr. Watson", baseTime, 30, null), owner);
        appointmentService.cancel(a2.getId().toString(), owner);

        assertThrows(ConflictException.class, () -> appointmentService.complete(a2.getId().toString(), admin));
    }

    @Test
    @DisplayName("complete() should throw NotFoundException if appointment does not exist")
    void shouldThrowNotFoundWhenCompletingMissingAppointment() {
        assertThrows(NotFoundException.class, () -> appointmentService.complete(UUID.randomUUID().toString(), admin));
    }

    @Test
    @DisplayName("cancel() should change status from SCHEDULED to CANCELLED")
    void shouldCancelScheduledAppointment() {
        LocalDateTime baseTime = LocalDateTime.now().plusDays(1).withHour(10).withMinute(0);
        Appointment created = appointmentService.create(
                new Appointment(null, vaccinatedDog, "Dr. House", baseTime, 30, null), owner);

        Appointment cancelled = appointmentService.cancel(created.getId().toString(), owner);
        assertEquals(AppointmentStatus.CANCELLED, cancelled.getStatus());

        Appointment reloaded = appointmentService.get(created.getId().toString(), owner);
        assertEquals(AppointmentStatus.CANCELLED, reloaded.getStatus());
    }

    @Test
    @DisplayName("cancel() should throw ConflictException when trying to cancel COMPLETED or already CANCELLED appointment")
    void shouldThrowConflictWhenCancellingCompletedOrCancelled() {
        LocalDateTime baseTime = LocalDateTime.now().plusDays(1).withHour(10).withMinute(0);
        Appointment created = appointmentService.create(
                new Appointment(null, vaccinatedDog, "Dr. House", baseTime, 30, null), owner);

        appointmentService.cancel(created.getId().toString(), owner);

        // Repeat cancel
        ConflictException exCancel = assertThrows(ConflictException.class, () -> appointmentService.cancel(created.getId().toString(), owner));
        assertEquals("Appointment is already cancelled", exCancel.getMessage());

        // Cancel completed
        Appointment a2 = appointmentService.create(
                new Appointment(null, unvaccinatedCat, "Dr. Watson", baseTime, 30, null), owner);
        appointmentService.complete(a2.getId().toString(), admin);

        ConflictException exComplete = assertThrows(ConflictException.class, () -> appointmentService.cancel(a2.getId().toString(), owner));
        assertEquals("Cannot cancel a completed appointment", exComplete.getMessage());
    }

    @Test
    @DisplayName("cancel() should free up doctor's time slot for rebooking")
    void shouldAllowRebookingTimeSlotOfCancelledAppointment() {
        LocalDateTime baseTime = LocalDateTime.now().plusDays(2).withHour(11).withMinute(0);
        Appointment initial = appointmentService.create(
                new Appointment(null, vaccinatedDog, "Dr. House", baseTime, 60, null), owner);

        // Cancel first appointment
        appointmentService.cancel(initial.getId().toString(), owner);

        // New booking at exact same time with same doctor must succeed
        Appointment rebooked = appointmentService.create(
                new Appointment(null, unvaccinatedCat, "Dr. House", baseTime, 60, null), owner);

        assertNotNull(rebooked.getId());
        assertEquals(AppointmentStatus.SCHEDULED, rebooked.getStatus());
    }

    @Test
    @DisplayName("complete() should free up doctor's time slot for rebooking")
    void shouldAllowRebookingTimeSlotOfCompletedAppointment() {
        LocalDateTime baseTime = LocalDateTime.now().plusDays(2).withHour(11).withMinute(0);
        Appointment initial = appointmentService.create(
                new Appointment(null, vaccinatedDog, "Dr. House", baseTime, 60, null), owner);

        // Complete first appointment
        appointmentService.complete(initial.getId().toString(), admin);

        // New booking at exact same time with same doctor must succeed
        Appointment rebooked = appointmentService.create(
                new Appointment(null, unvaccinatedCat, "Dr. House", baseTime, 60, null), owner);

        assertNotNull(rebooked.getId());
        assertEquals(AppointmentStatus.SCHEDULED, rebooked.getStatus());
    }

    @Test
    @DisplayName("update() should update appointment details without conflicting with itself")
    void shouldUpdateAppointmentSuccessfullyWithoutSelfConflict() {
        LocalDateTime baseTime = LocalDateTime.now().plusDays(2).withHour(15).withMinute(0);
        Appointment created = appointmentService.create(
                new Appointment(null, vaccinatedDog, "Dr. House", baseTime, 30, null), owner);

        // Update keeping exact same time slot and doctor, changing duration and notes
        Appointment updateData = new Appointment(null, unvaccinatedCat, "Dr. House", baseTime, 45, null, "Prescribed vitamins");
        Appointment updated = appointmentService.update(created.getId().toString(), updateData, owner);

        assertEquals(created.getId(), updated.getId());
        assertEquals(unvaccinatedCat.getId(), updated.getPet().getId());
        assertEquals(45, updated.getDurationMinutes());
        assertEquals("Prescribed vitamins", updated.getNotes());
    }

    @Test
    @DisplayName("update() should throw ConflictException if updated time overlaps with another appointment")
    void shouldThrowConflictWhenUpdatedAppointmentOverlapsAnother() {
        LocalDateTime t1 = LocalDateTime.now().plusDays(2).withHour(10).withMinute(0);
        LocalDateTime t2 = LocalDateTime.now().plusDays(2).withHour(11).withMinute(0);

        appointmentService.create(new Appointment(null, vaccinatedDog, "Dr. House", t1, 60, null), owner);
        Appointment a2 = appointmentService.create(new Appointment(null, unvaccinatedCat, "Dr. House", t2, 60, null), owner);

        // Try to update a2 to overlap with a1 (10:30 - 11:30)
        Appointment updatedA2 = new Appointment(null, unvaccinatedCat, "Dr. House", t1.plusMinutes(30), 60, null);

        assertThrows(ConflictException.class, () -> appointmentService.update(a2.getId().toString(), updatedA2, owner));
    }

    @Test
    @DisplayName("update() should throw ConflictException when trying to update non-SCHEDULED appointment")
    void shouldThrowConflictWhenUpdatingNonScheduledAppointment() {
        LocalDateTime baseTime = LocalDateTime.now().plusDays(2).withHour(10).withMinute(0);
        Appointment created = appointmentService.create(
                new Appointment(null, vaccinatedDog, "Dr. House", baseTime, 30, null), owner);

        appointmentService.complete(created.getId().toString(), admin);

        Appointment updateData = new Appointment(null, vaccinatedDog, "Dr. Watson", baseTime, 30, null);
        assertThrows(ConflictException.class, () -> appointmentService.update(created.getId().toString(), updateData, owner));
    }

    @Test
    @DisplayName("update() should throw ConflictException when updating pet to unvaccinated dog")
    void shouldThrowConflictWhenUpdatingToUnvaccinatedDog() {
        LocalDateTime baseTime = LocalDateTime.now().plusDays(2).withHour(10).withMinute(0);
        Appointment created = appointmentService.create(
                new Appointment(null, unvaccinatedCat, "Dr. House", baseTime, 30, null), owner);

        Appointment updateToUnvaccinatedDog = new Appointment(null, unvaccinatedDog, "Dr. House", baseTime, 30, null);
        assertThrows(ConflictException.class, () -> appointmentService.update(created.getId().toString(), updateToUnvaccinatedDog, owner));
    }

    @Test
    @DisplayName("delete() should remove appointment by id or throw NotFoundException")
    void shouldDeleteAppointmentOrThrowNotFound() {
        LocalDateTime baseTime = LocalDateTime.now().plusDays(2).withHour(10).withMinute(0);
        Appointment created = appointmentService.create(
                new Appointment(null, vaccinatedDog, "Dr. House", baseTime, 30, null), owner);

        appointmentService.delete(created.getId().toString(), owner);
        assertThrows(NotFoundException.class, () -> appointmentService.get(created.getId().toString(), owner));

        assertThrows(NotFoundException.class, () -> appointmentService.delete(UUID.randomUUID().toString(), owner));
    }

    @Test
    @DisplayName("access control should restrict appointments by pet owner and require ADMIN for complete()")
    void shouldEnforceAccessControlOnAppointments() {
        LocalDateTime t1 = LocalDateTime.now().plusDays(2).withHour(10).withMinute(0);
        LocalDateTime t2 = LocalDateTime.now().plusDays(2).withHour(11).withMinute(0);

        Appointment ownAppt = appointmentService.create(
                new Appointment(null, vaccinatedDog, "Dr. House", t1, 30, null), owner);
        Appointment otherAppt = appointmentService.create(
                new Appointment(null, otherUserCat, "Dr. Watson", t2, 30, null), otherUser);

        assertEquals(1, appointmentService.list(null, null, owner).size());
        assertEquals(1, appointmentService.listDetailed(owner).size());
        assertEquals(2, appointmentService.list(null, null, admin).size());
        assertEquals(2, appointmentService.listDetailed(admin).size());

        assertThrows(ForbiddenException.class, () -> appointmentService.create(
                new Appointment(null, otherUserCat, "Dr. House", t2.plusHours(1), 30, null), owner));
        assertThrows(ForbiddenException.class, () -> appointmentService.get(otherAppt.getId().toString(), owner));
        assertThrows(ForbiddenException.class, () -> appointmentService.cancel(otherAppt.getId().toString(), owner));
        assertThrows(ForbiddenException.class, () -> appointmentService.delete(otherAppt.getId().toString(), owner));

        assertThrows(ForbiddenException.class, () -> appointmentService.complete(ownAppt.getId().toString(), owner));
        Appointment completedByAdmin = appointmentService.complete(ownAppt.getId().toString(), admin);
        assertEquals(AppointmentStatus.COMPLETED, completedByAdmin.getStatus());
    }
}
