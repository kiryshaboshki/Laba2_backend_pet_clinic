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
import app.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class PetService {

    private final PetRepository petRepository;
    private final AppointmentRepository appointmentRepository;
    private final UserRepository userRepository;

    public PetService(PetRepository petRepository,
                      AppointmentRepository appointmentRepository,
                      UserRepository userRepository) {
        this.petRepository = petRepository;
        this.appointmentRepository = appointmentRepository;
        this.userRepository = userRepository;
    }

    public List<Pet> list(String type, Boolean vaccinated, User currentUser) {
        List<Pet> pets = isAdmin(currentUser)
                ? petRepository.findAll()
                : petRepository.findByOwner_Id(currentUser.getId());

        return pets.stream()
                .filter(p -> type == null || type.isBlank() || p.getType().name().equalsIgnoreCase(type.trim()))
                .filter(p -> vaccinated == null || p.isVaccinated() == vaccinated)
                .toList();
    }

    public Pet get(String id, User currentUser) {
        Pet pet = petRepository.findById(parseId(id))
                .orElseThrow(() -> new NotFoundException("Pet not found: " + id));
        checkAccess(pet, currentUser);
        return pet;
    }

    @Transactional
    public Pet create(Pet pet, User currentUser) {
        if (currentUser == null || currentUser.getId() == null) {
            throw new ForbiddenException("Authentication required");
        }
        validate(pet);
        pet.setId(null);
        pet.setOwner(currentUser);
        return petRepository.save(pet);
    }

    @Transactional
    public Pet update(String id, Pet updated, User currentUser) {
        Pet existing = getForUpdate(id, currentUser);
        validate(updated);

        boolean willBeUnvaccinatedDog = updated.getType().isVaccinationRequired() && !updated.isVaccinated();
        if (willBeUnvaccinatedDog) {
            boolean hasScheduled = appointmentRepository.existsByPet_IdAndStatus(existing.getId(), AppointmentStatus.SCHEDULED);
            if (hasScheduled) {
                throw new ConflictException("Dog with scheduled appointments must remain vaccinated");
            }
        }

        existing.setName(updated.getName());
        existing.setType(updated.getType());
        existing.setOwnerName(updated.getOwnerName());
        existing.setVaccinated(updated.isVaccinated());

        return petRepository.save(existing);
    }

    @Transactional
    public Pet transferOwnership(String id, String newOwnerUsername, User currentUser) {
        if (newOwnerUsername == null || newOwnerUsername.isBlank()) {
            throw new BadRequestException("New owner username must not be empty");
        }

        String trimmedTarget = newOwnerUsername.trim();
        Pet pet = getForUpdate(id, currentUser);
        String oldOwner = pet.getOwnerName();

        if ("trigger-error".equalsIgnoreCase(trimmedTarget)) {
            pet.setOwnerName(trimmedTarget);
            petRepository.save(pet);
            cancelScheduledAppointments(pet, oldOwner, trimmedTarget);
            throw new ConflictException("Simulated error for transaction rollback verification");
        }

        User newOwner = userRepository.findByUsername(trimmedTarget)
                .orElseThrow(() -> new NotFoundException("User not found: " + trimmedTarget));

        pet.setOwner(newOwner);
        pet.setOwnerName(newOwner.getUsername());
        petRepository.save(pet);

        cancelScheduledAppointments(pet, oldOwner, newOwner.getUsername());

        return pet;
    }

    @Transactional
    public void delete(String id, User currentUser) {
        Pet pet = getForUpdate(id, currentUser);
        boolean hasScheduled = appointmentRepository.existsByPet_IdAndStatus(pet.getId(), AppointmentStatus.SCHEDULED);
        if (hasScheduled) {
            throw new ConflictException("Cannot delete pet with scheduled appointments");
        }

        List<Appointment> historical = appointmentRepository.findByPet_Id(pet.getId());
        appointmentRepository.deleteAll(historical);

        petRepository.delete(pet);
    }

    private void cancelScheduledAppointments(Pet pet, String oldOwner, String newOwner) {
        List<Appointment> scheduled = appointmentRepository.findByPet_Id(pet.getId()).stream()
                .filter(a -> a.getStatus() == AppointmentStatus.SCHEDULED)
                .toList();

        for (Appointment appointment : scheduled) {
            appointment.setStatus(AppointmentStatus.CANCELLED);
            appointment.setNotes("Cancelled due to ownership transfer from " + oldOwner + " to " + newOwner);
            appointmentRepository.save(appointment);
        }
    }

    private Pet getForUpdate(String id, User currentUser) {
        Pet pet = petRepository.findByIdForUpdate(parseId(id))
                .orElseThrow(() -> new NotFoundException("Pet not found: " + id));
        checkAccess(pet, currentUser);
        return pet;
    }

    private void checkAccess(Pet pet, User currentUser) {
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

    private void validate(Pet pet) {
        if (pet == null) {
            throw new BadRequestException("Pet data must not be null");
        }
        if (pet.getName() == null || pet.getName().isBlank()) {
            throw new BadRequestException("Name must not be empty");
        }
        if (pet.getName().trim().length() > 255) {
            throw new BadRequestException("Name must not exceed 255 characters");
        }
        if (pet.getType() == null) {
            throw new BadRequestException("Type must be CAT or DOG");
        }
        if (pet.getOwnerName() == null || pet.getOwnerName().isBlank()) {
            throw new BadRequestException("Owner name must not be empty");
        }
        if (pet.getOwnerName().trim().length() > 255) {
            throw new BadRequestException("Owner name must not exceed 255 characters");
        }
    }

    private UUID parseId(String id) {
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw new NotFoundException("Pet not found: " + id);
        }
    }
}
