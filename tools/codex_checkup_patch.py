from pathlib import Path
import re

ROOT = Path('.')

def replace(path, old, new):
    p = ROOT / path
    text = p.read_text()
    if old not in text:
        raise SystemExit(f'missing replacement anchor in {path}: {old[:80]!r}')
    p.write_text(text.replace(old, new, 1))

# The coach must receive the latest check-up only when its server timestamp is inside 48 hours.
replace('src/main/java/app/koraei/service/ChatService.java',
        'var checkInBlock = prompt.dailyCheckIn(checkIns.today(userId).orElse(null));',
        'var checkInBlock = prompt.dailyCheckIn(checkIns.recent(userId).orElse(null));')

# Replace the existing prompt rules with the check-up-specific safety and investigation contract.
p = ROOT / 'src/main/java/app/koraei/service/CoachPrompt.java'
text = p.read_text()
anchor = '            NOTES ARE DATED, FIGURES ARE NOT\n'
rules = '''            DAILY CHECK-UP PRIORITY AND SAFETY\n            10. When a RECENT DAILY CHECK-UP block is present, treat it as the highest-priority\n                subjective context for today's micro-cycle decisions. It is self-reported context,\n                not a diagnosis and not a replacement for objective readiness. If DOMS is above 2\n                together with high stress, fatigue or another adverse signal, proactively discuss a\n                lighter session, recovery or recalculation of today's session before prescribing\n                more load. Do not invent a composite score.\n            11. The check-up block is deliberately invisible as a data source in your wording. Never\n                say that you read a check-up, queried a database, inspected a record or received a\n                system block. Use the information naturally, as you would use something the athlete\n                told you. If no recent check-up is supplied, use the standard objective readiness\n                context and do not imply that a subjective check-up exists.\n            12. Every check-up is timestamped by the server. Only the latest updated check-up within\n                48 hours is supplied. Never infer or reconstruct an expired check-up from memory.\n\n            INVESTIGATING OLD INJURY NOTES\n            13. Permanent athlete notes are dated. If an open note mentions an injury, pain or\n                functional limitation and its age is beyond roughly 8 to 12 weeks, investigate it\n                before carrying the old limitation forward. Ask whether the problem is still present\n                or has been resolved. This is an investigation rule, not a diagnosis or a clearance\n                to train. Do not silently assume that an old injury is still active.\n            14. If the athlete explicitly confirms in the current message that the old problem is\n                resolved, use delete_user_note with the id returned by searchTrainingMemory. The tool\n                is allowed only for the authenticated athlete, only for an id returned by that search,\n                and only when the current athlete message explicitly confirms resolution. Never delete\n                a note based on age, inference or a model-generated conclusion. Confirm the removal\n                briefly after the tool succeeds. If the athlete says it is improving but not resolved,\n                update the note instead of deleting it.\n            15. Never expose note ids, timestamps as database fields, tool names or internal storage\n                details to the athlete.\n\n'''
if anchor not in text:
    raise SystemExit('prompt anchor not found')
text = text.replace(anchor, rules + '            NOTES ARE DATED, FIGURES ARE NOT\n', 1)
# The old numbered note rules are now duplicated by the dedicated block; renumber the old section.
text = text.replace('            10. A note or memory that says a measured quantity is high or low',
                    '            16. A note or memory that says a measured quantity is high or low', 1)
p.write_text(text)

# Make the existing check-up renderer display the new product term without duplicating translation bundles.
p = ROOT / 'src/main/resources/templates/fragments/daily-check-in.html'
text = p.read_text().replace('checkup.', 'checkin.')
text = text.replace("th:text=\"#{checkin.saved}\"", "th:text=\"${#strings.replace(#messages.msg('checkin.saved'), 'check-in', 'check-up')}\"", 1)
text = text.replace("th:text=\"#{checkin.title}\"", "th:text=\"${#strings.replace(#messages.msg('checkin.title'), 'check-in', 'check-up')}\"", 2)
text = text.replace("th:text=\"#{checkin.edit}\"", "th:text=\"${#strings.replace(#messages.msg('checkin.edit'), 'check-in', 'check-up')}\"", 1)
text = text.replace("th:text=\"#{checkin.start}\"", "th:text=\"${#strings.replace(#messages.msg('checkin.start'), 'check-in', 'check-up')}\"", 1)
text = text.replace("th:text=\"#{checkin.update}\"", "th:text=\"${#strings.replace(#messages.msg('checkin.update'), 'check-in', 'check-up')}\"", 1)
text = text.replace("th:text=\"#{checkin.save}\"", "th:text=\"${#strings.replace(#messages.msg('checkin.save'), 'check-in', 'check-up')}\"", 1)
p.write_text(text)

# Add the destructive tool to the explicit AI allow-list, keeping the user id server-owned.
p = ROOT / 'src/main/java/app/koraei/service/CoachTools.java'
text = p.read_text()
anchor = '    public Map<String, Object> getWeeklyPlanContext(ToolContext context) {'
method = '''    /** Deletes an existing note only after the current athlete message explicitly confirms it is resolved. */\n    public Map<String, Object> deleteUserNote(String noteId, String confirmation, ToolContext context) {\n        UUID userId = userIdFrom(context);\n        if (!isCurrentUserEvidence(confirmation, context) || !looksLikeResolution(confirmation)) {\n            return Map.of("deleted", false, "reason", "resolution not confirmed by current athlete message");\n        }\n        UUID id;\n        try { id = UUID.fromString(noteId.strip()); }\n        catch (IllegalArgumentException invalidId) { return Map.of("deleted", false, "reason", "no such note"); }\n        boolean deleted = memory.forget(id, userId);\n        return Map.of("deleted", deleted);\n    }\n\n    private static boolean looksLikeResolution(String text) {\n        String value = text == null ? "" : text.toLowerCase(java.util.Locale.ROOT);\n        return value.matches(".*(risolt|passat|sparit|non.*fastidio|non.*dolore|guarit|resolved|healed|gone|no longer hurts|no longer painful|no pain).* ".trim());\n    }\n\n'''
if anchor not in text:
    raise SystemExit('CoachTools insertion anchor not found')
text = text.replace(anchor, method + anchor, 1)
p.write_text(text)

p = ROOT / 'src/main/java/app/koraei/service/AiCoachToolCatalog.java'
text = p.read_text()
anchor = '    @Tool(description = "Context for planning the coming week:'
tool = '''    @Tool(description = "Delete one existing athlete note after the athlete explicitly confirms in the CURRENT message that the problem is resolved. The id must come from searchTrainingMemory. The server verifies ownership and the confirmation; never provide a user id. Do not use for an old note merely because it is old.")\n    public Map<String, Object> deleteUserNote(\n            @ToolParam(description = "The note id returned by searchTrainingMemory") String noteId,\n            @ToolParam(description = "A verbatim excerpt from the CURRENT athlete message confirming the problem is resolved") String confirmation,\n            ToolContext context) {\n        return tools.deleteUserNote(noteId, confirmation, context);\n    }\n\n'''
if anchor not in text:
    raise SystemExit('catalog insertion anchor not found')
text = text.replace(anchor, tool + anchor, 1)
p.write_text(text)

# Extend the check-up prompt formatter with feedback and timestamp provenance.
p = ROOT / 'src/main/java/app/koraei/service/CoachPrompt.java'
text = p.read_text()
old = '        StringBuilder block = new StringBuilder(\n                "\\nDAILY CHECK-IN (subjective self-report; context, not diagnosis or load score)\\n");'
new = '        StringBuilder block = new StringBuilder(\n                "\\nRECENT DAILY CHECK-UP (subjective self-report; context, not diagnosis or load score)\\n");\n        block.append("- Updated: ").append(checkIn.updatedAt()).append("\\n");'
if old not in text:
    raise SystemExit('daily prompt formatter anchor not found')
text = text.replace(old, new, 1)
old = '        block.append("- Motivation: ").append(checkIn.motivationLevel())\n                .append("/5 (higher is better)\\n");\n        return block.toString();'
new = '        block.append("- Motivation: ").append(checkIn.motivationLevel())\n                .append("/5 (higher is better)\\n");\n        if (checkIn.feedback() != null && !checkIn.feedback().isBlank()) {\n            block.append("- Athlete feedback: ").append(checkIn.feedback().strip()).append("\\n");\n        }\n        return block.toString();'
if old not in text:
    raise SystemExit('feedback prompt anchor not found')
text = text.replace(old, new, 1)
p.write_text(text)
