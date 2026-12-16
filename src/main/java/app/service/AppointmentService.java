package app.service;

import app.domain.Appointment;
import app.domain.AppointmentStatus;
import app.domain.Pet;
import app.domain.Role;
import app.domain.User;
import app.exception.BadRequestException;
import app.exception.ConflictException;
import app.exception.ForbiddenException;
import app.exception.NotFoundException;
import app.repository.AppointmentRepository;
import app.repository.PetRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

@Service
public class AppointmentService {

    private final AppointmentRepository appointmentRepository;
    private final PetRepository petRepository;
    private final TransactionTemplate transactionTemplate;
    private final ConcurrentHashMap<String, ReentrantLock> vetLocks = new ConcurrentHashMap<>();

    public AppointmentService(AppointmentRepository appointmentRepository, PetRepository petRepository) {
        this.appointmentRepository = appointmentRepository;
        this.petRepository = petRepository;
        this.transactionTemplate = null;
    }

    @Autowired
    public AppointmentService(AppointmentRepository appointmentRepository,
                              PetRepository petRepository,
                              PlatformTransactionManager transactionManager) {
        this.appointmentRepository = appointmentRepository;
        this.petRepository = petRepository;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public List<Appointment> list(String vetName, AppointmentStatus status, User currentUser) {
        List<Appointment> appointments = isAdmin(currentUser)
                ? appointmentRepository.findAll()
                : appointmentRepository.findAllByOwnerIdWithPet(currentUser.getId());

        return appointments.stream()
                .filter(a -> vetName == null || vetName.isBlank() || a.getVetName().equalsIgnoreCase(vetName.trim()))
                .filter(a -> status == null || a.getStatus() == status)
                .toList();
    }

    public List<Appointment> listDetailed(User currentUser) {
        if (isAdmin(currentUser)) {
            return appointmentRepository.findAllWithPet();
        }
        return appointmentRepository.findAllByOwnerIdWithPet(currentUser.getId());
    }

    public Appointment get(String id, User currentUser) {
        Appointment appointment = appointmentRepository.findById(parseId(id))
                .orElseThrow(() -> new NotFoundException("Appointment not found: " + id));
        checkAccess(appointment, currentUser);
        return appointment;
    }

    public Appointment create(Appointment appointment, User currentUser) {
        if (appointment == null || appointment.getVetName() == null || appointment.getVetName().isBlank()) {
            return executeInTransaction(() -> {
                validate(appointment, null, currentUser);
                return appointment;
            });
        }

        ReentrantLock lock = vetLocks.computeIfAbsent(vetKey(appointment.getVetName()), k -> new ReentrantLock());
        lock.lock();
        try {
            return executeInTransaction(() -> {
                validate(appointment, null, currentUser);
                appointment.setId(null);
                appointment.setStatus(AppointmentStatus.SCHEDULED);
                return appointmentRepository.save(appointment);
            });
        } finally {
            lock.unlock();
        }
    }

    public Appointment update(String id, Appointment updated, User currentUser) {
        if (updated == null || updated.getVetName() == null || updated.getVetName().isBlank()) {
            return executeInTransaction(() -> doUpdate(id, updated, currentUser));
        }

        ReentrantLock lock = vetLocks.computeIfAbsent(vetKey(updated.getVetName()), k -> new ReentrantLock());
        lock.lock();
        try {
            return executeInTransaction(() -> doUpdate(id, updated, currentUser));
        } finally {
            lock.unlock();
        }
    }

    private Appointment doUpdate(String id, Appointment updated, User currentUser) {
        Appointment existing = get(id, currentUser);
        if (existing.getStatus() != AppointmentStatus.SCHEDULED) {
            throw new ConflictException("Only SCHEDULED appointments can be updated");
        }

        validate(updated, existing.getId(), currentUser);

        existing.setPet(updated.getPet());
        existing.setVetName(updated.getVetName());
        existing.setDateTime(updated.getDateTime());
        existing.setDurationMinutes(updated.getDurationMinutes());
        existing.setNotes(updated.getNotes());

        return appointmentRepository.save(existing);
    }

    @Transactional
    public void delete(String id, User currentUser) {
        Appointment appointment = get(id, currentUser);
        appointmentRepository.delete(appointment);
    }

    @Transactional
    public Appointment complete(String id, User currentUser) {
        if (!isAdmin(currentUser)) {
            throw new ForbiddenException("Only administrators can complete appointments");
        }
        Appointment appointment = appointmentRepository.findById(parseId(id))
                .orElseThrow(() -> new NotFoundException("Appointment not found: " + id));
        if (appointment.getStatus() != AppointmentStatus.SCHEDULED) {
            throw new ConflictException("Only SCHEDULED appointments can be completed");
        }
        appointment.setStatus(AppointmentStatus.COMPLETED);
        return appointmentRepository.save(appointment);
    }

    @Transactional
    public Appointment cancel(String id, User currentUser) {
        Appointment appointment = get(id, currentUser);
        if (appointment.getStatus() == AppointmentStatus.COMPLETED) {
            throw new ConflictException("Cannot cancel a completed appointment");
        }
        if (appointment.getStatus() == AppointmentStatus.CANCELLED) {
            throw new ConflictException("Appointment is already cancelled");
        }
        appointment.setStatus(AppointmentStatus.CANCELLED);
        return appointmentRepository.save(appointment);
    }

    private Appointment executeInTransaction(Supplier<Appointment> action) {
        if (transactionTemplate == null) {
            return action.get();
        }
        return transactionTemplate.execute(status -> action.get());
    }

    private String vetKey(String vetName) {
        return vetName.trim().toLowerCase(Locale.ROOT);
    }

    private void validate(Appointment appointment, UUID currentId, User currentUser) {
        if (appointment == null) {
            throw new BadRequestException("Appointment data must not be null");
        }

        if (appointment.getVetName() == null || appointment.getVetName().isBlank()) {
            throw new BadRequestException("Vet name must not be empty");
        }
        if (appointment.getVetName().trim().length() > 255) {
            throw new BadRequestException("Vet name must not exceed 255 characters");
        }
        if (appointment.getNotes() != null && appointment.getNotes().length() > 1000) {
            throw new BadRequestException("Notes must not exceed 1000 characters");
        }

        if (appointment.getPet() == null || appointment.getPet().getId() == null) {
            throw new BadRequestException("Pet ID must not be empty");
        }

        Pet pet = petRepository.findById(appointment.getPet().getId())
                .orElseThrow(() -> new NotFoundException("Pet not found: " + appointment.getPet().getId()));
        checkPetAccess(pet, currentUser);
        appointment.setPet(pet);

        if (pet.getType().isVaccinationRequired() && !pet.isVaccinated()) {
            throw new ConflictException("Dog must be vaccinated before appointment");
        }

        if (appointment.getDateTime() == null || appointment.getDateTime().isBefore(LocalDateTime.now())) {
            throw new BadRequestException("Appointment date must be in the future");
        }

        if (appointment.getDurationMinutes() <= 0) {
            throw new BadRequestException("Duration must be positive");
        }

        LocalDateTime newStart = appointment.getDateTime();
        LocalDateTime newEnd = newStart.plusMinutes(appointment.getDurationMinutes());

        for (Appointment existing : appointmentRepository.findAll()) {
            if (existing.getStatus() != AppointmentStatus.SCHEDULED) continue;
            if (existing.getId() != null && existing.getId().equals(currentId)) continue;

            if (existing.getVetName().equalsIgnoreCase(appointment.getVetName())) {
                LocalDateTime existingStart = existing.getDateTime();
                LocalDateTime existingEnd = existingStart.plusMinutes(existing.getDurationMinutes());
                if (newStart.isBefore(existingEnd) && existingStart.isBefore(newEnd)) {
                    throw new ConflictException("Vet is already booked at this time");
                }
            }
        }
    }

    private void checkAccess(Appointment appointment, User currentUser) {
        checkPetAccess(appointment.getPet(), currentUser);
    }

    private void checkPetAccess(Pet pet, User currentUser) {
        if (currentUser == null || currentUser.getId() == null) {
            throw new ForbiddenException("Access denied");
        }
        if (isAdmin(currentUser)) {
            return;
        }
        if (pet.getOwner() == null || !currentUser.getId().equals(pet.getOwner().getId())) {
            throw new ForbiddenException("Access denied to pet: " + pet.getId());
        }
    }

    private boolean isAdmin(User user) {
        return user != null && user.getRole() == Role.ADMIN;
    }

    private UUID parseId(String id) {
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw new NotFoundException("Appointment not found: " + id);
        }
    }
}
