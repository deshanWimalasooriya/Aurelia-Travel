package com.aureliatravel.backend.controller;

import com.aureliatravel.backend.security.AuthUserPrincipal;
import com.aureliatravel.backend.service.TripProposalService;
import com.aureliatravel.backend.service.TripProposalService.TripEdit;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** Trip changes in two steps: preview them as a proposal, then apply it. */
@RestController
@RequestMapping("/api/trips/{tripId}")
public class TripProposalController {

    public record ProposalRequest(List<TripEdit> edits) {}

    private final TripProposalService proposals;

    public TripProposalController(TripProposalService proposals) {
        this.proposals = proposals;
    }

    /** The saved trip with the stop ids that edits refer to. */
    @GetMapping("/edit-view")
    public Map<String, Object> editView(@PathVariable Long tripId,
                                        @AuthenticationPrincipal AuthUserPrincipal principal) {
        return Map.of("success", true, "data", proposals.editView(tripId, principal));
    }

    @PostMapping("/proposals")
    public Map<String, Object> propose(@PathVariable Long tripId,
                                       @RequestBody ProposalRequest request,
                                       @AuthenticationPrincipal AuthUserPrincipal principal) {
        return Map.of("success", true, "data", proposals.propose(tripId, request.edits(), principal));
    }

    @PostMapping("/proposals/{proposalId}/apply")
    public Map<String, Object> apply(@PathVariable Long tripId, @PathVariable Long proposalId,
                                     @AuthenticationPrincipal AuthUserPrincipal principal) {
        return Map.of("success", true, "message", "Trip updated",
                "data", proposals.apply(tripId, proposalId, principal));
    }

    @DeleteMapping("/proposals/{proposalId}")
    public Map<String, Object> dismiss(@PathVariable Long tripId, @PathVariable Long proposalId,
                                       @AuthenticationPrincipal AuthUserPrincipal principal) {
        proposals.dismiss(tripId, proposalId, principal);
        return Map.of("success", true, "message", "Proposal dismissed");
    }
}
