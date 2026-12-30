# Import from Microsoft To Do

*[Nederlands](import-microsoft-to-do.nl.md) · [Deutsch](import-microsoft-to-do.de.md)*

Bring your lists and tasks from Microsoft To Do to Minnodo. You do this once, in your browser.
Nothing changes in Microsoft To Do: Minnodo only reads.

## Import your lists

1. Open Minnodo in Nextcloud, in your browser. You cannot start an import in the Android app.
2. Choose **Settings** at the bottom left, then **Import**, then **Import from Microsoft To Do**.
3. You see a code. Choose **Copy code**, then **Open the page**. A page of Microsoft opens in a new
   tab.
4. Enter the code there and sign in with the account you use for Microsoft To Do. Microsoft asks
   whether the app may read your tasks. Agree.
5. Go back to the tab with Minnodo. Your lists appear by themselves after a few seconds.
6. Choose the lists you want. Turn off **Import completed tasks too** if you only want the open ones.
7. Choose **Import**, and keep the page open until it says the import is done.

Your tasks are now in Minnodo. In the Android app they appear with the next sync.

## What comes along

| Comes along | Does not come along |
|---|---|
| Lists and their names | My Day |
| Tasks, with notes and stars | Groups of lists |
| Due dates and repeats | Themes |
| Steps | Who you share a list with, and who a task is assigned to |
| Categories | Your own order: the oldest task comes first |
| Files | The *Flagged email* list |
| Reminders still to come | Reminders of the past |

Good to know:

- Your list *Tasks* goes into the list *Tasks* you already have. Every other list becomes a new one.
- A shared list becomes a list of your own. To share it again, use **Share list** in Minnodo. Let one
  person import it, or each of you gets a separate copy.
- Categories may get another colour.
- A repeat such as "the second Tuesday of the month" becomes monthly. Check the date of those tasks.

## If something goes wrong

**I do not see Import in the settings.** Your administrator has to turn it on first. Send them
[these steps](../nextcloud-app.md#microsoft-to-do).

**The code has expired.** You have about 15 minutes to enter it. Choose **Try again** for a new code.

**Microsoft says I need approval, or refuses.** This can happen with an account of your work or
school. Your organisation decides which apps may read your tasks; ask its IT department.

**The import seems to stand still.** If Microsoft or your server does not answer, Minnodo waits and tries
again by itself. The window says so. Keep the page open.

**The import stopped with an error.** Choose **Try again**. It goes on where it was. With a lot of tasks
or files you may have to sign in again halfway.

**Some files are missing.** They are too large, do not fit in your space for attachments, or could not be fetched. The names
are in the list at the end of the import. You can still get them from Microsoft To Do.

**I closed the window or the page too early.** What was imported stays. Import the
same lists again: Minnodo adds what is missing.

**Can I import a list again?** Yes. Tasks that are already in Minnodo stay as they are, so later changes in
Microsoft To Do do not come along. Imported tasks you deleted in Minnodo come back.

**I have tasks twice.** Version 1.1.0 added everything again with each import. Ask your administrator for
a newer version and import the same list once more, with **Import completed tasks too** turned on. That
removes the double tasks. A double task you changed, completed or put in My Day stays; delete
it yourself if you do not need it.

## Your privacy

- You enter your password on Microsoft's page only. Minnodo never sees it.
- Your Nextcloud server gets your tasks straight from Microsoft. Nobody else is in between.
- Minnodo can read your tasks, not change them, and forgets the access when you close the window.
- Microsoft may keep the app in the list of apps you gave access. You can remove it there, in the
  settings of your Microsoft account.
