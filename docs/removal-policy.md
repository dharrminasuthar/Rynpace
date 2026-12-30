# Confirmations and recovery

Selection, cancellation and confirmation always refer to the record being shown. Confirming a permanent operation authorizes that specific record once. Dismissing the dialog, replacing the selection or backing out must leave it in place.

| User action | Safeguard | Scope |
|---|---|---|
| Delete one diary food | Timed undo | Restores the row including its portion, nutritional details and original slot. An expired token cannot be reused. |
| Unfavorite | Undo for the most recent removal, eight seconds | Reinstates a matching favorite once. Earlier diary logs are independent. |
| Remove a recipe | Confirm named recipe | Earlier portions in the diary do not change. |
| Remove a hydration entry | Confirm amount and time | Only the selected log changes. |
| Clear checked groceries or remove one | Confirm selected item or checked subset | The subset identity changes if the selection changes. The checkbox remains a separate action. |
| Delete a progress photo | Confirm date and pose from list or detail | Removes the reference and retires eligible private media. There is no file undo. |
| Delete a measurement, mobility entry or pain record | Confirm entry | Targets the selected history row. |
| Delete a habit or supplement | Confirm name and check-in impact | Affected completions are removed. Review schedules separately. |
| Remove a reminder | Confirm the schedule | Existing diary logs stay. |
| Delete a saved workout, cardio record, template or exercise | Confirm the selected record | A saved workout owns its sets. A template and completed history have separate lifetimes. Editing an unsaved set in a draft is not a saved-session deletion. |
| Remove an editor | Confirm member | Group history retains prior names. The final member is protected. |
| Delete a family group | Confirm the scope of the group | Includes that group’s members, plans and goals. A personal grocery copy is independent. |
| Delete a shared goal or meal plan | Confirm the selected item | Includes progress owned by that goal. |
| End a fast | End the active session | The completed fast stays in history. The screen offers no erase-history action. |
| Clear chat, remove a model profile or disconnect an external tool | Confirm scope | Local credentials and local content are separate from provider records and keys. |
| Erase all app data | Typed confirmation in Privacy | Android clears the app’s storage. Export a backup before starting. No undo. |

## Regression checks

Run the tests matching `issue10_`, `issue135_`, `issue140_`, `groceryListSheet_`, `issue2_progressPhotos`, `audit11_`, `issue133_` and `issue47_`. Check rapid activation of a single confirmation, changing selections before approving, cancellation, expiration with the UI thread delayed, duplicate undo and retained photo references.

Use a disposable install to test system erasure. Check the pinned widget before requesting reset and again after relaunch. On a simulated storage failure, verify the affected row and any linked files are consistent, display an actionable error and retry. A successful callback alone cannot establish that every storage failure path is safe.
