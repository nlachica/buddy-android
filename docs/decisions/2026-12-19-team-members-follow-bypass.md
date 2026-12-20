# Working team members of a Bypass chat skip Buddy's cards like the leader

- `ChatHub.approvalsFor` gives a member `bypass` through `Bypass.memberApprovals`: it works, it is still in the lead
  chat's team, the team isn't look-only, and no notification rule's run is going in the lead chat. Else a card.
- It is read at each card, so a change of the mode or the team applies to the member's next step.
- Every card Bypass keeps for the leader stays, and a member gets no tool or permission it didn't have.
- "Routine allowed" is not inherited. The skipped step is noted in the member's own chat.
- A card Bypass skipped doesn't cover the page's "Are you sure?" dialog that follows (`BrowserTools`).
- Why and alternatives: `docs/features/059-team-bypass/decisions.md`. It reverses 042's "members never".
