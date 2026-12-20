# Verification: 061-team-schedules

| Done-when item | Evidence | Result |
|---|---|---|

## Before the fix

At fcbc3f04, a temporary SchedulesWaitTest assertion drove the unchanged
atWork and due on the first poll with a free leader and a running member.
Both direct and assigned work produced `expected:<START> but was:<WAIT>`
for each of Later b/x, plan b and event b. JUnit 4.13.2 ran 19 tests,
with only the new test failing (all six comparisons). Removed the temporary
edit pending step 7.

The focused Gradle command failed at JVM startup (Java 21 could not mark a
memory page executable). Local fallback uses javac 17, generated resource IDs,
an API 35 jar, Android and Wear stubs and JUnitCore in a temporary directory.
The build copy omits an unrelated API 36 call in ControlIndicator. This does
not exercise Android callbacks, alarms, real helpers or a packaged build.

VERDICT: PARTIAL
