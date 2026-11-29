package org.studycircle;

import java.security.Principal;
import java.time.ZoneId;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import static org.studycircle.Models.*;

@Controller
class WebController {
    private final StudyCircleRepository repository;
    private final StudyCircleService service;

    WebController(StudyCircleRepository repository, StudyCircleService service) {
        this.repository = repository;
        this.service = service;
    }

    @GetMapping({"/login", "/register"})
    String access(Principal principal, HttpServletRequest request, Model model) {
        if (principal != null) return "redirect:/";
        model.addAttribute("register", request.getServletPath().equals("/register"));
        return "access";
    }

    @PostMapping("/register")
    String register(@RequestParam String name, @RequestParam String email, @RequestParam String password,
                    RedirectAttributes flash) {
        try {
            service.register(name, email, password);
            return "redirect:/login?registered";
        } catch (IllegalArgumentException error) {
            flash.addFlashAttribute("problem", error.getMessage());
            flash.addFlashAttribute("email", email);
            flash.addFlashAttribute("name", name);
            return "redirect:/register";
        }
    }

    @GetMapping("/")
    String overview(Principal principal, Model model) {
        Student student = student(principal, model);
        model.addAttribute("doubts", repository.ownDoubts(student.id()));
        model.addAttribute("meetings", repository.meetings(student.id()).stream().limit(3).toList());
        return "overview";
    }

    @GetMapping("/explore")
    String explore(Principal principal, Model model) {
        student(principal, model);
        model.addAttribute("doubts", repository.openDoubts());
        return "explore";
    }

    @GetMapping("/doubts/new")
    String newDoubt(Principal principal, Model model) {
        student(principal, model);
        return "new-doubt";
    }

    @PostMapping("/doubts")
    String postDoubt(Principal principal, @RequestParam String title, @RequestParam String description,
                     @RequestParam String tags, RedirectAttributes flash) {
        try {
            long id = service.postDoubt(student(principal).id(), title, description, tags);
            return "redirect:/doubts/" + id + "/matches";
        } catch (IllegalArgumentException error) {
            flash.addFlashAttribute("problem", error.getMessage());
            flash.addFlashAttribute("title", title);
            flash.addFlashAttribute("description", description);
            flash.addFlashAttribute("tags", tags);
            return "redirect:/doubts/new";
        }
    }

    @GetMapping("/doubts/{id}/matches")
    String matches(Principal principal, @PathVariable long id, Model model) {
        Student student = student(principal, model);
        Matches matches = service.matches(student.id(), id);
        model.addAttribute("matches", matches);
        model.addAttribute("doubts", List.of(matches.doubt()));
        model.addAttribute("zone", ZoneId.systemDefault().getId());
        return "matches";
    }

    @GetMapping("/topics")
    String topics(Principal principal, Model model) {
        Student student = student(principal, model);
        if (!model.containsAttribute("tags")) {
            model.addAttribute("tags", String.join(", ", repository.helperTags(student.id())));
        }
        return "topics";
    }

    @PostMapping("/topics")
    String updateTopics(Principal principal, @RequestParam String tags, RedirectAttributes flash) {
        try {
            service.updateTopics(student(principal).id(), tags);
            flash.addFlashAttribute("notice", "Helper topics saved.");
        } catch (IllegalArgumentException error) {
            flash.addFlashAttribute("problem", error.getMessage());
            flash.addFlashAttribute("tags", tags);
        }
        return "redirect:/topics";
    }

    @GetMapping("/sessions")
    String sessions(Principal principal, Model model) {
        Student student = student(principal, model);
        model.addAttribute("meetings", repository.meetings(student.id()));
        return "sessions";
    }

    @PostMapping("/sessions")
    String book(Principal principal, @RequestParam long doubtId, @RequestParam(required = false) List<String> member,
                @RequestParam String time, @RequestParam String location, RedirectAttributes flash) {
        try {
            return "redirect:/sessions/" + service.book(student(principal).id(), doubtId, member, time, location);
        } catch (IllegalArgumentException error) {
            flash.addFlashAttribute("problem", error.getMessage());
            flash.addFlashAttribute("location", location);
            flash.addFlashAttribute("time", time);
            flash.addFlashAttribute("selected", member == null ? List.of() : member);
            return "redirect:/doubts/" + doubtId + "/matches";
        }
    }

    @GetMapping("/sessions/{id}")
    String meeting(Principal principal, @PathVariable long id, Model model) {
        Student student = student(principal, model);
        Meeting meeting = service.meeting(student.id(), id);
        List<Member> members = repository.members(id);
        model.addAttribute("meeting", meeting);
        model.addAttribute("members", members);
        model.addAttribute("responses", members.stream().filter(member -> member.feedback() != null).count());
        model.addAttribute("mine", members.stream().filter(member -> member.studentId() == student.id())
                .findFirst().orElseThrow());
        model.addAttribute("outcomes", Outcome.values());
        return "meeting";
    }

    @PostMapping("/sessions/{id}/held")
    String held(Principal principal, @PathVariable long id, RedirectAttributes flash) {
        try {
            service.markHeld(student(principal).id(), id);
        } catch (IllegalArgumentException error) {
            flash.addFlashAttribute("problem", error.getMessage());
        }
        return "redirect:/sessions/" + id;
    }

    @PostMapping("/sessions/{id}/feedback")
    String feedback(Principal principal, @PathVariable long id, @RequestParam String outcome,
                    @RequestParam(required = false) Integer before, @RequestParam(required = false) Integer after,
                    @RequestParam(defaultValue = "") String note, RedirectAttributes flash) {
        try {
            service.feedback(student(principal).id(), id, outcome, before, after, note);
            flash.addFlashAttribute("notice", "Feedback saved.");
        } catch (IllegalArgumentException error) {
            flash.addFlashAttribute("problem", error.getMessage());
        }
        return "redirect:/sessions/" + id;
    }

    private Student student(Principal principal) {
        return repository.findStudent(principal.getName()).orElseThrow();
    }

    private Student student(Principal principal, Model model) {
        Student student = student(principal);
        model.addAttribute("meId", student.id());
        model.addAttribute("meName", student.name());
        return student;
    }
}
