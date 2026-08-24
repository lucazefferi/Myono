# Production scope

This file describes current product behaviour. Historical design documents such as `SPEC.md` and
`DECISIONS.md` may describe features that existed earlier or were deliberately removed; when they
conflict with this file and the current code, this file and the code are authoritative for the
production build.

## Account data controls

As of 25 August 2026, Koræi does **not** provide a synchronous self-service ZIP export from the web
application. The former `POST /privacy/export` endpoint and ZIP-generation code were removed from
the production scope so a large account cannot turn one browser request into an unbounded database,
memory and filesystem workload.

The following self-service controls remain:

- delete the account and its stored data after password confirmation;
- erase recorded history while keeping the account and profile, after password confirmation;
- delete individual activities and AI-memory notes through their normal product controls.

Removing the ZIP button does not remove an individual's legal rights. Requests for access or data
portability must be handled operationally through the contact channel stated in the privacy notice,
within the applicable legal deadlines. The privacy notice must contain real controller/contact
information before public registration is opened; placeholders are not production-ready contact
details.

## Documentation rule

Current product, deployment and marketing documentation must not claim that users can download a ZIP
archive from inside the application. Historical notes may say that an export was previously built,
but must be read as history rather than current behaviour.
