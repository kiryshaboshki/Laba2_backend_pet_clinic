package app.controller;

import app.domain.Appointment;
import app.domain.AppointmentStatus;
import app.domain.Pet;
import app.domain.User;
import app.exception.BadRequestException;
import app.exception.NotFoundException;
import app.service.AppointmentService;
import app.service.UserService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/appointments")
@SuppressWarnings("unused")
public class AppointmentController {

    private final AppointmentService appointmentService;
    private final UserService userService;

    public AppointmentController(AppointmentService appointmentService, UserService userService) {
        this.appointmentService = appointmentService;
        this.userService = userService;
    }

    @GetMapping
    public List<Appointment> list(
            @RequestParam(required = false) String vetName,
            @RequestParam(required = false) String status,
            Principal principal) {
        AppointmentStatus appointmentStatus = null;
        if (status != null && !status.isBlank()) {
            try {
                appointmentStatus = AppointmentStatus.valueOf(status.toUpperCase());
            } catch (IllegalArgumentException e) {
                throw new BadRequestException("Invalid status. Use SCHEDULED, COMPLETED or CANCELLED");
            }
        }
        return appointmentService.list(vetName, appointmentStatus, currentUser(principal));
    }

    @GetMapping("/detailed")
    public List<Appointment> listDetailed(Principal principal) {
        return appointmentService.listDetailed(currentUser(principal));
    }

    @GetMapping("/{id}")
    public Appointment get(@PathVariable String id, Principal principal) {
        return appointmentService.get(id, currentUser(principal));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Appointment create(@RequestBody AppointmentRequest request, Principal principal) {
        return appointmentService.create(request.toAppointment(), currentUser(principal));
    }

    @PutMapping("/{id}")
    public Appointment update(@PathVariable String id, @RequestBody AppointmentRequest request, Principal principal) {
        return appointmentService.update(id, request.toAppointment(), currentUser(principal));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id, Principal principal) {
        appointmentService.delete(id, currentUser(principal));
    }

    @PostMapping("/{id}/complete")
    public Appointment complete(@PathVariable String id, Principal principal) {
        return appointmentService.complete(id, currentUser(principal));
    }

    @PostMapping("/{id}/cancel")
    public Appointment cancel(@PathVariable String id, Principal principal) {
        return appointmentService.cancel(id, currentUser(principal));
    }

    private User currentUser(Principal principal) {
        return userService.getByUsername(principal.getName());
    }

    public record AppointmentRequest(
            String petId,
            String vetName,
            LocalDateTime dateTime,
            int durationMinutes,
            String notes
    ) {
        Appointment toAppointment() {
            if (petId == null || petId.isBlank()) {
                throw new BadRequestException("Pet ID must not be empty");
            }
            UUID parsedPetId;
            try {
                parsedPetId = UUID.fromString(petId);
            } catch (IllegalArgumentException e) {
                throw new NotFoundException("Pet not found: " + petId);
            }
            Pet pet = new Pet();
            pet.setId(parsedPetId);
            Appointment appointment = new Appointment();
            appointment.setPet(pet);
            appointment.setVetName(vetName);
            appointment.setDateTime(dateTime);
            appointment.setDurationMinutes(durationMinutes);
            appointment.setNotes(notes);
            return appointment;
        }
    }
}
