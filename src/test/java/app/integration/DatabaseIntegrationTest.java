package app.integration;

import app.domain.Appointment;
import app.domain.AppointmentStatus;
import app.domain.Pet;
import app.domain.PetType;
import app.domain.Role;
import app.domain.User;
import app.repository.AppointmentRepository;
import app.repository.PetRepository;
import app.repository.UserRepository;
import app.service.AppointmentService;
import app.service.PetService;
import app.service.UserService;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;

@SpringBootTest
@DisplayName("Database Integration Tests - Persistence, Transactions & Relationships")
class DatabaseIntegrationTest extends AbstractPostgresIntegrationTest {

    @Autowired
    private PetService petService;

    @Autowired
    private AppointmentService appointmentService;

    @Autowired
    private UserService userService;

    @Autowired
    private PetRepository petRepository;

    @SpyBean
    private AppointmentRepository appointmentRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private User testOwner;

    @BeforeEach
    void cleanUp() {
        reset(appointmentRepository);
        appointmentRepository.deleteAll();
        petRepository.deleteAll();
        userRepository.findAll().stream()
                .filter(u -> !"admin".equals(u.getUsername()))
                .forEach(userRepository::delete);
        testOwner = userService.register("test_owner", "password123");
    }

    @Test
    @Transactional
    @DisplayName("Persist related User, Pet and Appointment with foreign key integrity")
    void shouldPersistPetAndAppointmentRelationship() {
        Pet pet = new Pet(null, "Murka", PetType.CAT, "Elena", true);
        Pet savedPet = petService.create(pet, testOwner);
        assertNotNull(savedPet.getId());
        assertEquals(testOwner.getId(), savedPet.getOwner().getId());

        LocalDateTime time = LocalDateTime.now().plusDays(2).withHour(10).withMinute(0);
        Appointment appointment = new Appointment(null, savedPet, "Dr. Aibolit", time, 30, AppointmentStatus.SCHEDULED, "Routine checkup");
        Appointment savedAppointment = appointmentService.create(appointment, testOwner);
        assertNotNull(savedAppointment.getId());

        Appointment reloaded = appointmentRepository.findById(savedAppointment.getId()).orElseThrow();
        assertEquals("Dr. Aibolit", reloaded.getVetName());
        assertEquals("Routine checkup", reloaded.getNotes());
        assertEquals(savedPet.getId(), reloaded.getPet().getId());
        assertEquals("Murka", reloaded.getPet().getName());
    }

    @Test
    @DisplayName("Atomic operation modifying multiple related resources with rollback on failure")
    void shouldRollbackAllChangesWhenErrorOccursInTransaction() {
        User newOwner = userService.register("new_owner", "password123");
        Pet pet = petService.create(new Pet(null, "Rex", PetType.DOG, "Original Owner", true), testOwner);

        LocalDateTime time1 = LocalDateTime.now().plusDays(1).withHour(10).withMinute(0);
        LocalDateTime time2 = LocalDateTime.now().plusDays(2).withHour(11).withMinute(0);
        Appointment a1 = appointmentRepository.save(new Appointment(null, pet, "Dr. House", time1, 30, AppointmentStatus.SCHEDULED));
        Appointment a2 = appointmentRepository.save(new Appointment(null, pet, "Dr. Watson", time2, 30, AppointmentStatus.SCHEDULED));

        doThrow(new RuntimeException("Simulated persistence failure"))
                .when(appointmentRepository).save(any(Appointment.class));

        try {
            assertThrows(RuntimeException.class, () ->
                    petService.transferOwnership(pet.getId().toString(), newOwner.getUsername(), testOwner));
        } finally {
            reset(appointmentRepository);
        }

        Pet petAfterRollback = petRepository.findById(pet.getId()).orElseThrow();
        assertEquals("Original Owner", petAfterRollback.getOwnerName());
        assertEquals(testOwner.getId(), petAfterRollback.getOwner().getId());

        Appointment a1AfterRollback = appointmentRepository.findById(a1.getId()).orElseThrow();
        Appointment a2AfterRollback = appointmentRepository.findById(a2.getId()).orElseThrow();
        assertEquals(AppointmentStatus.SCHEDULED, a1AfterRollback.getStatus());
        assertEquals(AppointmentStatus.SCHEDULED, a2AfterRollback.getStatus());
        assertNull(a1AfterRollback.getNotes());
    }

    @Test
    @DisplayName("Fetch list of resources with related objects without N+1 problem on 30+ items")
    void shouldFetchListWithRelatedEntitiesEfficiently() {
        List<Appointment> createdAppointments = new ArrayList<>();

        for (int i = 1; i <= 30; i++) {
            Pet pet = petRepository.save(new Pet(null, "Pet-" + i, PetType.CAT, "Owner-" + i, true, testOwner));
            LocalDateTime time = LocalDateTime.now().plusDays(i).withHour(10).withMinute(0);
            Appointment appt = new Appointment(null, pet, "Dr. Vet-" + i, time, 30, AppointmentStatus.SCHEDULED, "Note " + i);
            createdAppointments.add(appointmentRepository.save(appt));
        }

        assertEquals(30, createdAppointments.size());

        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();

        List<Appointment> detailedList = appointmentService.listDetailed(testOwner);

        long queryCount = statistics.getPrepareStatementCount();
        assertEquals(1, queryCount, "Expected single SQL query via JOIN FETCH, but executed: " + queryCount);
        assertEquals(30, detailedList.size());
        for (Appointment a : detailedList) {
            assertNotNull(a.getPet());
            assertNotNull(a.getPet().getName());
        }
    }

    @Test
    @DisplayName("Default admin account should exist with ADMIN role")
    void shouldHaveSeededAdminAccount() {
        User admin = userService.getByUsername("admin");
        assertEquals(Role.ADMIN, admin.getRole());
    }
}
