# Minnodo specification

Draft, started 14 December 2026. This document says **what** Minnodo does. How it is built is in
the other documents in this folder (see the [index](README.md)).

Each point is marked:

- **Decided:** agreed with the owner.
- **Proposed:** a default to build unless the owner changes it.
- **Open:** still to be decided; ask before building it.

Where this specification says nothing, Minnodo does what Microsoft To Do does.

## Contents

- [Direction](#direction)
- [The parts](#the-parts)
- [Smart lists](#smart-lists)
- [Lists](#lists)
- [Tasks](#tasks)
- [My Day](#my-day)
- [Repeating tasks](#repeating-tasks)
- [Sharing and assigning](#sharing-and-assigning)
- [Reminders and notifications](#reminders-and-notifications)
- [Search](#search)
- [Importing](#importing)
- [Settings](#settings)
- [Web client](#web-client)
- [Android app](#android-app)
- [Nextcloud integration](#nextcloud-integration)
- [Languages](#languages)
- [Supported versions](#supported-versions)
- [Later](#later)
- [Never](#never)
- [Open questions](#open-questions)

## Direction

- **Decided:** Minnodo replaces Microsoft To Do completely. The first version does everything To
  Do does, without To Do's Microsoft integrations, and without extras of its own. Extras come
  in a later version.
- **Decided:** To Do decides *what* is on the screen and *where*. The platform decides how it
  looks: Nextcloud's components and theming (including dark mode) in the web client, Material 3
  in the colours of your Nextcloud on Android.
- **Decided:** tasks are stored in Minnodo's own database tables on the Nextcloud server, not in
  CalDAV calendars. Other task apps cannot see them. Showing tasks in a calendar may come
  later (see [Later](#later)).
- **Decided:** no analytics, no tracking, and no calls to servers other than the user's own
  Nextcloud. The one exception is [importing](#importing): while a user imports from another app,
  the Nextcloud server reads from that app.

## The parts

- **Decided:** three parts in this one repository:
  - the **server**: a Nextcloud app (`minnodo`) with its own tables and API;
  - the **web client**: the app's page inside Nextcloud;
  - the **Android app**: libraries plus a development app, Minnodo Dev. Finished, published
    apps are built from these libraries in other repositories.
- **Decided:** the Android app works fully offline. The web client needs a connection, like the
  rest of Nextcloud.

## Smart lists

Smart lists collect tasks from all lists. Nobody can rename, delete or share them.

| Smart list | Shows | Can be turned off |
|---|---|---|
| **My Day** | Tasks you added to My Day today. See [My Day](#my-day). | No |
| **Important** | Tasks marked important (starred), not completed. | Yes |
| **Planned** | Tasks with a due date, or with a reminder of yours, not completed. | Yes |
| **Assigned to me** | Tasks assigned to you, not completed. | Yes |
| **All** | All tasks that are not completed, grouped by list. | Yes (off by default) |
| **Completed** | All completed tasks, grouped by list. | Yes (off by default) |
| **Tasks** | Your default list: a real list, not a filter. See [Lists](#lists). | No |

- **Decided:** the smart lists above, as in To Do. To Do's *Flagged email* is not included
  (see [Never](#never)).
- **Decided:** the setting *Auto-hide empty smart lists* hides a smart list while it has no
  tasks.
- **Decided:** *Planned* groups its tasks into **Earlier** (overdue), **Today**, **Tomorrow**,
  **Later this week**, **Next week** and **Later**, and has a filter: *All planned*, *Overdue*,
  *Today*, *Tomorrow*, *This week*. A task with only a reminder is grouped by the reminder's
  date.
- **Decided:** adding a task in a smart list puts it in the default list *Tasks*, with the smart
  list's property: in *Important* it is starred, in *My Day* it is added to My Day, in *Planned*
  it is due today. In *Assigned to me* it is assigned to you.
- **Decided:** weeks (in *Planned* and in its filter) start on the user's first day of the week,
  taken from Nextcloud; see [Your settings](#your-settings).
- **Decided:** the order without a sort choice.
  - *My Day*: starred tasks first, then in the order they were added or dragged; its completed
    tasks below, the last completed first.
  - *Important* and *Assigned to me*: in the order of the lists in the navigation, and within a
    list as the list shows them.
  - *Planned*: by due date, and on the same date in the order of the lists.
  - *All*: by list; *Completed*: by list, the last completed first.
  - In a smart list a task shows the name of its list; outside My Day it also shows whether it is
    in My Day.

## Lists

### The default list

- **Decided:** every user has one default list, **Tasks**. It cannot be renamed, deleted or
  shared. The server creates it the first time the user opens Minnodo.

### Your own lists

- **Decided:** you can create, rename and delete lists, as many as you like.
- **Decided:** an emoji at the start of a list's name is shown as the list's icon instead of the
  standard list icon, as in To Do ("🛒 Groceries").
- **Decided:** a list has a **theme**: one of a set of colours.
- **Decided:** besides the colours, a few **backgrounds** made for Minnodo: gradients and simple
  shapes in the same colours, drawn by the app itself. They look the same on the web and on
  Android, and need no licence. There are no photos.
- **Decided:** the theme belongs to the list, so every member of a shared list sees the same
  theme.
- **Decided:** *Change theme* in the list's menu shows the colours and the backgrounds; a choice
  applies at once. Only the owner can change it, the default list's too. The list's name and its
  icon in the navigation take the theme's colour.
- **Decided:** the smart lists have no theme. To Do lets you change their theme too; that can
  come later as a setting.
- **Decided:** *Duplicate list* copies a list.
- **Decided:** the copy has the tasks that are not completed, with their steps, but not the
  members, assignments or attachments. The copy is yours and is not shared.
- **Decided:** the copy is called "<name> (copy)" and has the same theme. It goes right after
  the original, in the same group, and opens at once. The tasks keep their order, and their steps
  stay ticked or not. *Duplicate list* is in the list's menu and in its menu in the navigation.
- **Decided:** *Print list* prints the list's tasks with their steps and due dates.
- **Decided:** the printout has the list's name and its tasks that are not completed, in the
  order the list shows them, with a star for important tasks, the due date and the steps, ticked
  or not. *Print list* is in the list's menu.
- **Decided:** deleting a list asks for confirmation when the setting *Confirm before deleting*
  is on (the default), and deletes it for every member.

### List groups

- **Decided:** you can put lists in **groups**, and collapse and expand a group. A group is
  yours alone: members of a shared list put it in their own groups, or in none.
- **Decided:** *Ungroup lists* removes the group and keeps its lists.
- **Decided:** you can drag lists and groups to change their order. The order is yours alone.
- **Decided:** the default list *Tasks* stays at the top, above your lists and groups. Lists you
  never moved come after the others, the oldest first.
- **Decided:** a new group goes at the bottom. *Ungroup lists* puts its lists where the group
  was, in their order.
- **Decided:** besides dragging, a list's menu offers its group: *No group* or one of yours. A
  list put in a group goes to its bottom; a list taken out of one goes right after it.

### Showing a list

- **Decided:** sort a list by **importance**, **due date**, **added to My Day**,
  **alphabetically** or **creation date**, ascending or descending, or keep your own order by
  dragging. The sort choice is yours alone, per list.
- **Decided:** each sort has a natural direction: starred first, the earliest due date first,
  those in My Day first, A to Z, the newest first. Tasks without a due date are always last.
  Tasks that are equal on the sort keep your own order.
- **Decided:** a sorted list shows *Sorted by …* above its tasks, with a button that reverses
  the order and one that removes the sort. While a list is sorted, its tasks cannot be reordered
  by dragging.
- **Decided:** *Move starred tasks to top* applies only to your own order.
- **Decided:** completed tasks are listed under a collapsible *Completed* heading below the
  others. You can hide them per list (*Hide completed tasks*).
- **Decided:** *Hide completed tasks* is in the list's menu.
- **Decided:** the same sort choices work in the smart lists.
- **Decided:** each smart list offers the choices that make sense in it: *My Day* all but
  *added to My Day*, *Important* all but *importance*, *Assigned to me* and *All* every choice.
  *Planned* and *Completed* have their own order and no sort choices. *All* stays grouped by list
  and sorts within each list. The sort of a smart list is a setting, the same on every device.

## Tasks

### What a task has

- **Decided:**

  | Field | Notes |
  |---|---|
  | **Title** | Required. |
  | **Completed** | Checkbox. Records who completed it and when. |
  | **Important** | The star. |
  | **Steps** | A checklist inside the task; see [Steps](#steps). |
  | **My Day** | Whether it is in *your* My Day today; see [My Day](#my-day). |
  | **Reminder** | A date and time; *yours alone*; see [Reminders](#reminders-and-notifications). |
  | **Due date** | A date, without a time. |
  | **Repeat** | See [Repeating tasks](#repeating-tasks). |
  | **Categories** | Any number of coloured categories; see [Categories](#categories). |
  | **Attachments** | Files of at most 25 MB each; see [Attachments](#attachments). |
  | **Note** | Free text. |
  | **Assigned to** | One member of a shared list; see [Sharing](#sharing-and-assigning). |

- **Decided:** the task shows when it was created, and in a shared list who created it. A
  completed task in a shared list shows who completed it and when.
- **Decided:** the note is plain text; links in it can be clicked.

### Adding a task

- **Decided:** type a title and press Enter. The bar where you type has buttons to set a due
  date, a reminder and a repeat before you add the task.
- **Decided:** a button shows what it set until the task is added, and then starts empty again.
  A repeat without a due date makes the task due today, as it does on a task.
- **Decided:** the setting *Add new tasks on top* puts new tasks at the top of the list instead
  of the bottom. **Decided:** a task added in My Day also goes to the top of My Day.
- **Decided:** the due date choices are those of To Do: *Today*, *Tomorrow*, *Next week* (next
  Monday) and *Pick a date*.
- **Decided:** the reminder choices are those of To Do: *Later today* (four hours from now,
  rounded up to the hour), *Tomorrow* (09:00), *Next week* (next Monday 09:00) and *Pick a date &
  time*. *Later today* is not offered after 19:00, when it would fall after midnight.

### Working with tasks

- **Decided:** complete a task by ticking it; untick to make it active again. The setting *Play
  completion sound* plays a short sound.
- **Decided:** the setting *Move starred tasks to top* keeps important tasks at the top of a
  list.
- **Decided:** the menu of a task (right-click on the web, long press on Android) offers what To
  Do's does: *Add to My Day* or *Remove from My Day*, *Mark as important*, *Mark as completed*,
  *Due today*, *Due tomorrow*, *Pick a date*, *Remove due date*, *Move task to…*, *Copy task
  to…*, *Create new list from this task* and *Delete task*.
- **Decided:** *Move task to…* offers your other lists, *Copy task to…* all of them, in the
  order of the navigation.
- **Decided:** the copy goes to the bottom of the list, or to its top with *Add new tasks on
  top*. It is not completed and has the task's title, note, importance, due date, repeat,
  categories and steps, ticked as they are. It does not have the assignment, the attachments, or
  anyone's My Day or reminder.
- **Decided:** *Create new list from this task* makes a list named after the task, moves the
  task into it and opens it. The list is yours and is not shared.
- **Decided:** drag a task onto another list to move it, or onto My Day to add it there.
- **Decided:** a task moved to another list goes to its bottom, or to its top with *Add new
  tasks on top*. Drag a task within its list to reorder it, in your own order. Of the smart lists
  only *My Day* can be reordered by dragging.
- **Decided:** moving a task to another list removes its assignment, as in To Do.
- **Decided:** deleting asks for confirmation when *Confirm before deleting* is on.
- **Decided:** after deleting, a message with *Undo* is shown for a few seconds. The deletion
  is sent to the server only when that message is gone. Once deleted, a task cannot be brought
  back. On the web the message is Nextcloud's own, which stays for ten seconds; a deletion that
  is still waiting when the page closes is sent at once.

### Steps

- **Decided:** steps have a title and a checkbox. You can add, rename, tick, reorder and delete
  them, and *Promote to task* turns a step into a task of its own in the same list.
- **Decided:** a task in a list shows how many of its steps are done ("1 of 3").
- **Decided:** a new step goes at the bottom. *Promote to task* adds the new task at the bottom of
  the same list, with only the step's title, and removes the step.
- **Decided:** a step is reordered by dragging its handle, which shows next to the step, so its
  title can still be selected and edited.
- **Decided:** deleting a step asks for confirmation when *Confirm before deleting* is on, as
  deleting a task does.

### Categories

- **Decided:** categories have a name and a colour. You manage your own categories (create,
  rename, recolour, delete) and give a task any number of them.
- **Decided:** a task stores its categories by name. Each user sees a category in the colour of
  their own category with that name, or in grey when they have none. This is how Outlook
  handles categories, and it lets members of a shared list keep their own colours.
- **Decided:** a new user starts with To Do's six categories, named in their language: *Blue
  category*, *Green category*, *Orange category*, *Purple category*, *Red category* and *Yellow
  category*, each in its colour.
- **Decided:** in the settings your categories are in alphabetical order. You add one by typing
  its name; it gets the first colour of the palette you do not use yet. You rename it in place,
  pick another colour from the palette, or delete it. Two categories cannot have the same name,
  ignoring case.
- **Decided:** renaming a category also renames it on every task in your lists that has it,
  shared lists included. Deleting a category leaves it on the tasks, in grey, as Outlook does;
  you take it off a task in the task's details.
- **Decided:** *Pick a category* in a task's details shows your categories, ticked when the task
  has them, the task's other categories in grey, and a field that makes a new category and gives
  it to the task at once. The task's categories are shown next to it, each with a cross to take
  it off, and in the list under the task's title, each in its colour.

### Attachments

- **Decided:** you can add files to a task, at most 25 MB each. Every member of the list can
  open them. They are deleted with the task.
- **Decided:** attachments are stored by the app on the server, not in the user's Nextcloud
  Files. They do not count towards the user's storage quota.
- **Decided:** on Android a file is downloaded only when you open it, and kept in a cache. A
  file added without a connection is uploaded as soon as there is one.
- **Decided:** the administrator can change the 25 MB limit (see
  [Administrator settings](#administrator-settings)).
- **Decided:** the administrator can set how much space a user's attachments may take in total.
- **Decided:** it counts the attachments the user added, in all lists, shared lists included.
  There is no limit by default. A file that does not fit is refused, and the app says why; the
  files already there stay.
- **Decided:** a file's name has at most 255 characters, without folders. The server gives the
  file its type from the name.
- **Decided:** *Add file* (a paperclip) in a task's details comes after the categories and
  before the note, as in To Do. You can choose several files at once, or drop files onto the
  task. Each file shows with its icon, name and size; one on its way shows with a spinner. A file
  that is too large or does not fit is refused with a message that says why. A file larger than
  the limit is refused before it is sent.
- **Decided:** clicking a file on the web opens images, videos, audio and PDFs in Nextcloud's
  Viewer, as Files and Mail do; other files are downloaded. A file's menu has *Download* and
  *Delete file*.
- **Decided:** any member can delete a file. Deleting asks first when *Confirm before deleting*
  is on, as for a step. It cannot be undone: the server deletes the file at once.
- **Decided:** who added a file is not shown.
- **Decided:** a task with files shows a paperclip in the list.

## My Day

- **Decided:** My Day is a fresh list every day. You add tasks to it from any list; at midnight
  it is empty again. The tasks stay in their own lists.
- **Decided:** My Day is yours alone. In a shared list, each member has their own My Day.
- **Decided:** the setting *Show "Due today" tasks in My Day* adds tasks that are due today
  automatically.
- **Decided:** those tasks come after the tasks you added to My Day, and are not among the
  suggestions. Completed, they show under My Day's completed tasks.
- **Decided:** you can order My Day by dragging, or with the sort choices.
- **Decided:** dragging a task that is there because it is due today adds it to My Day, at the
  place where it is dropped.
- **Decided:** a **Suggestions** panel helps you fill My Day.
- **Decided:** the suggestions, without any AI, in this order:
  1. **Overdue**: due before today.
  2. **Due today and tomorrow.**
  3. **Earlier in My Day**: tasks that were in your My Day on an earlier day and are not
     completed.
  4. **Recently added**: tasks you created in the last seven days that have no due date.

  Each group shows at most ten tasks. A task is never in two groups, and tasks already in My Day
  are left out.
- **Decided:** each group of suggestions shows the most relevant first: *Overdue* the latest due
  date first, *Due today and tomorrow* the earliest first, *Earlier in My Day* the latest day
  first, *Recently added* the newest first. A task is in the first group it fits, even when that
  group is full.
- **Decided:** "today" is the day in the user's own time zone.

## Repeating tasks

- **Decided:** a task can repeat **daily**, on **weekdays** (Monday to Friday), **weekly**,
  **monthly** or **yearly**, or with a **custom** rule: every *n* days, weeks (on chosen days of
  the week), months or years.
- **Decided:** as in To Do, completing a repeating task creates the next one: a new task in the
  same list with the next due date. The completed task stays in *Completed*.
- **Decided:** setting a repeat on a task without a due date makes it due today.
- **Decided:** a weekly repeat keeps the first day of the week of whoever sets it, as in To Do.
  *Every n weeks* counts its weeks from that day, so every member of a shared list gets the same
  next date, whatever their own first day of the week.
- **Decided:** removing the due date also stops the repeat, as in To Do.
- **Decided:** the next task gets the same title, note, importance, categories, assignment and
  repeat, and the steps, all unticked. Attachments are not copied. Every user who had a reminder
  on the completed task gets one on the next task, moved by the same number of days as the due
  date. My Day is not copied.
- **Decided:** the next due date is the first date after the current due date that fits the
  rule. *Monthly* keeps the day of the month, or uses the last day of a shorter month. *Yearly*
  on 29 February uses 28 February in other years.
- **Decided:** making a completed repeating task active again does not remove the next one.
- **Decided:** when two devices complete the same task without a connection, only one next task
  appears. The sync protocol makes sure of that (see [sync.md](sync.md#repeating-tasks)).

## Sharing and assigning

### Who can join

- **Decided:** the owner of a list can share it with:
  - **users** of the same Nextcloud, found with Nextcloud's normal search for sharing;
  - **groups** of the same Nextcloud: whoever is in the group, now or later, has the list;
  - anyone with an account on the same Nextcloud who opens the list's **invite link**.
- **Decided:** no sharing with people on other servers (federation) and no public links.
- **Decided:** the default list *Tasks* cannot be shared.
- **Decided:** sharing follows the sharing settings of the Nextcloud server, such as "allow
  sharing only with users in your own groups", "allow sharing with groups" and "exclude groups
  from sharing". Users and groups are found with Nextcloud's own search for sharing. When the
  server no longer lets the owner share, they cannot add members or make a link, and their invite
  links stop working; members keep the list.
- **Decided:** a shared list has a people icon in the navigation. The list's header has a
  *Share list* button and the avatars of its members.

### What members can do

- **Decided:** members can add, edit, complete, move and delete tasks and steps, add and remove
  attachments, and assign tasks.
- **Decided:** only the owner can rename the list, change its theme, delete it and manage who
  has access. This is what To Do does. Members see *Leave list* in the list's menu instead.
- **Decided:** the owner can remove members, turn the invite link off (*Limit access to current
  members*), and *Stop sharing*, which removes all members and the link.
- **Decided:** a member can leave a list. A member of a group share can leave too; the list is
  then gone for them alone.
- **Decided:** the owner can make a new invite link; the old one then stops working.

### Joining with a link

- **Decided:** opening an invite link while logged in to the same Nextcloud shows the list's name
  and owner, with a button to join.
- **Decided:** on Android, *Join a list* accepts a pasted invite link. Tapping an invite link on
  the phone opens it in the browser, where the web client handles it.

### Assigning

- **Decided:** a task in a shared list can be assigned to one member. The assignee gets a
  notification, and the task shows up in their *Assigned to me*.
- **Decided:** when the assignee leaves or is removed, the task is no longer assigned. That also
  holds when they lose the list because they left a group that has it.
- **Decided:** an assigned task shows the assignee's avatar and name in its row. The task's
  details have *Assign to*, with everyone who has the list.
- **Decided:** a task assigned to you says *Assigned to you*, in its row and in its details,
  instead of your name.

### Users that are deleted

- **Decided:** when a user is deleted from Nextcloud, Minnodo removes their data. Lists they
  owned are handed over or deleted.
- **Decided:** a list goes to the member who was added to it first as a user (not through a
  group). When there is none, the list is deleted. Tasks created or completed by the deleted user
  keep showing that, as "Deleted user".

## Reminders and notifications

### Reminders

- **Decided:** a reminder is personal: only the user who set it is reminded, also in a shared
  list, and also when the task is assigned to someone else. This is how To Do works.
- **Decided:** the Android app sets its own alarms for reminders. They go off on time, also
  without a connection.
- **Decided:** a completed task gives no reminder.
- **Decided:** a task with a reminder shows a bell in its row, with the reminder's day and time
  ("Tomorrow 09:00"). A reminder that has passed stays there in the usual colour; red is for a
  due date that has passed.
- **Decided:** a reminder that is more than a day old when the server gets to it gives no
  Nextcloud notification. Making a completed task active again thus does not bring up a
  reminder that passed in the meantime.

### Activity in shared lists

- **Decided:** as in To Do, members of a shared list are notified when:
  - someone joins the list by its invite link;
  - someone adds, completes, makes active again or deletes a task;
  - a task is assigned to them.
- **Decided:** the setting *Shared list activity* turns these notifications off, and those of
  the next point too. Your own changes never notify you.
- **Decided:** whoever is given access to a list by someone else, as a user or through a group, is
  notified ("Anna shared 🛒 Groceries with you"). The other members are not: only joining by the
  link tells them, so sharing with a large group does not flood them.
- **Decided:** a task moved into a shared list counts as added for that list's members; the list
  it left gives no notification. The next task of a repeating task is not "added", and changes the
  server makes itself, such as handing over a list, notify no one.

### Where they appear

- **Decided:** **Android** shows reminders and activity itself. A reminder has a button to
  complete the task. Activity reaches the phone at the next sync: when the app is closed, that
  can take up to 15 minutes.
- **Decided:** the **server** also posts reminders and activity as Nextcloud notifications: the
  bell in the web interface, and Nextcloud's desktop and mobile apps. A reminder there can be up
  to five minutes late, because it comes from Nextcloud's background jobs.
- **Decided:** a Nextcloud notification disappears everywhere as soon as it is dealt with: the
  task is completed, or the notification is opened or dismissed.
- **Decided:** the setting *Also via Nextcloud notifications* (on by default) turns the
  Nextcloud notifications off. That is for people who also have the Nextcloud app on their phone
  and do not want everything twice.
- **Decided:** a Nextcloud notification for a reminder has a button *Mark as completed*. For a
  repeating task the server then creates the next task, as a device would.
- **Decided:** a Nextcloud notification opens its task, or for activity and sharing its list, in
  the web client, and that counts as opening it: the notification disappears.
- **Decided:** activity by one person in one list within ten minutes is combined into one
  notification, with the titles of the tasks below it. One kind of change gives "Anna added 3
  tasks to 🛒 Groceries"; mixed changes give "Anna made 4 changes in 🛒 Groceries". A
  notification that was opened or dismissed is not added to: the next change starts a new one.

## Search

- **Decided:** search finds tasks in all your lists by title, note and steps.
- **Decided:** results are grouped by list; completed tasks are hidden unless you choose to show
  them.
- **Decided:** the search field is at the top of the navigation, and the results show while you
  type. A task is found when every word you type is in its title, its note or one of its steps.
  Capitals and accents do not matter: "creme" finds "Crème brûlée".
- **Decided:** the lists come in the order of the navigation, the tasks of each list in that
  list's own order. Opening a task shows it next to the results.
- **Decided:** emptying the field goes back to where you were; opening a list or a smart list
  ends the search. The results have their own address, so Back and Forward work.
- **Decided:** on Android search works without a connection.

## Importing

- **Decided:** a user can import lists and tasks from another task app. **Microsoft To Do** is the
  first; the import is built so that others can be added.
- **Decided:** for Microsoft To Do the user signs in with a code on Microsoft's own page. Minnodo
  never sees the password, can only read, and forgets the access when the import closes. The
  Nextcloud server connects to Microsoft only during an import a user started.
- **Decided:** an administrator first registers an app with Microsoft and enters its client ID (see
  [Administrator settings](#administrator-settings)). Until then nobody sees the import.
- **Proposed:** *Import* is in the settings of the web client. Android has no import of its own; what
  was imported arrives there with the next sync.
- **Proposed:** the user chooses which lists to import, and whether completed tasks come too; both
  start with everything. The dialog shows how far it is. *Stop* keeps what was imported so far, and
  after a failure *Try again* goes on where it was.
- **Proposed:** when the other app or the server does not answer, the import tries again by itself for
  about two minutes before it says that it failed. One task or file that cannot be imported does not
  stop the rest; the dialog says so at the end.
- **Proposed:** what comes along: a list's name; a task's title, note, star, due date, repeat,
  categories, steps, files, when it was created and when it was completed; and reminders still to
  come. A category the user does not have is added.
- **Proposed:** To Do's list *Tasks* goes into the user's own *Tasks*; every other list becomes a new
  list. Importing a list again adds only what is not in Minnodo: what was imported before stays as it
  is, and what the user deleted since then comes back.
- **Proposed:** Microsoft does not give My Day, list groups, themes, assignments and the order of
  tasks, so those do not come along; tasks come with the oldest first. A shared list becomes a list
  of the user alone. *Flagged email* is not offered.
- **Proposed:** a repeat that To Do itself cannot make, such as the second Tuesday of every month,
  becomes monthly or yearly. A completed task comes without its repeat.
- **Proposed:** a file above the largest attachment, or that does not fit in the user's space for
  attachments, is left out, and so is one that cannot be fetched; the dialog names it at the end.

## Settings

### Your settings

- **Decided:** a setting Nextcloud already has is taken from Nextcloud, and Minnodo has none of
  its own for it. So far that is the **first day of the week**: the one the user chose in
  Nextcloud's personal settings, or else the one of their Nextcloud locale. It applies on the web
  and on Android, to *Planned* and to the calendars to pick a date, and a weekly repeat keeps the
  one of whoever set it (see [Repeating tasks](#repeating-tasks)).
- **Decided:** these settings, as in To Do, with these defaults. Each is yours alone and the same
  on every device.

  | Setting | Default |
  |---|---|
  | Confirm before deleting | On |
  | Add new tasks on top | Off |
  | Move starred tasks to top | On |
  | Play completion sound | On |
  | Show "Due today" tasks in My Day | Off |
  | Smart lists shown: Important, Planned, Assigned to me, All, Completed | On, on, on, off, off |
  | Auto-hide empty smart lists | Off |
  | Reminders | On |
  | Shared list activity | On |
  | Also via Nextcloud notifications | On |
  | Show right-click menus (web only) | On |

- **Decided:** your categories are managed in the settings too.
- **Decided:** the web client has To Do's setting *Show right-click menus*.
- **Decided:** with it on, right-clicking a task opens the task's menu where the pointer is, and
  right-clicking a list, a group or a step opens its menu. In a text field the browser's own menu
  stays, for copying and pasting. With it off, the browser's menu shows everywhere.
- **Decided:** the theme (light or dark) follows Nextcloud on the web and the system on Android;
  there is no separate setting.

### Administrator settings

- **Decided:** the app has a page in Nextcloud's administration settings, in a section
  *Minnodo* of its own. An administrator can hand it to a group, as Nextcloud allows for its own
  pages.
- **Decided:** on it:
  - **sync interval** while an app is open: 5 seconds by default, from 2 to 60;
  - **largest attachment**, in MB: 25 MB by default;
  - **attachments per user**, in total, in GB: no limit by default;
  - the **client ID** of the app registered with Microsoft, for [importing](#importing) from Microsoft
    To Do: none by default.
- **Decided:** a change is saved as soon as you leave the field. A value that is not valid is not
  saved, and the field says why.
- **Decided:** the page warns when PHP accepts smaller uploads than the largest attachment, and
  when Nextcloud's background jobs do not run with cron, so that reminders may come late. That
  warning links to the basic settings.

## Web client

- **Decided:** the web client is the app's page inside Nextcloud, with Nextcloud's own header,
  navigation, components and theming.
- **Decided:** the layout of To Do on the web, built from Nextcloud's components:
  - **navigation on the left**: the smart lists, then your lists and groups, with *New list* and
    *New group* at the bottom;
  - **the list in the middle**: its name, its theme as background, the sort and list menus, the
    bar to add a task, the tasks, and the *Completed* heading;
  - **the task on the right**: a sidebar with all its fields, opened by clicking a task.
- **Decided:** drag and drop for tasks (to another list, to My Day, to reorder) and for lists
  and groups.
- **Decided:** keyboard shortcuts as in To Do. A browser keeps Ctrl+N, Ctrl+T and the like for
  itself, and Ctrl+F is Nextcloud's own search, so the web client takes To Do's letters without
  Ctrl:
  - **N** goes to the bar to add a task; **L** starts a new list;
  - **T** adds a task to My Day or takes it out of it; **D** marks it as completed or not
    completed. Both act on the task that has the focus, or else on the task open on the right;
  - **F** goes to the search field; **R** syncs at once;
  - the **arrow keys** go to the task above or below, **Enter** opens it, and **Escape** closes
    the task or the suggestions on the right.

  To Do's Ctrl+V and Ctrl+1 are left out: pasting is the browser's, and Nextcloud has its own
  button to open and close the navigation.
- **Decided:** the shortcuts do nothing while you type in a field or while a dialog or a menu is
  open. Nextcloud's setting *Disable all keyboard shortcuts*, under *Appearance and
  accessibility*, turns them off; Minnodo has no setting of its own for them. The settings list
  them.
- **Decided:** every list and task has its own address, so it can be bookmarked and linked to.
- **Decided:** while the tab is open, changes by others show up within a few seconds.

## Android app

- **Decided:** Kotlin, Jetpack Compose and Material 3. The minimum is Android 12.
- **Decided:** the app is in the colours of your Nextcloud, as the web client is: your own colour
  if you chose one in Nextcloud, else the server's, made into Material 3 colours as Nextcloud's
  own Android apps make them. Light or dark follows the phone. Before you log in, and on a server
  without a colour, the app takes the colours of your wallpaper (Material You).
- **Decided:** everything works offline. Changes are synced when the app opens, right after
  every change, every few seconds while the app is open, and every 15 minutes in the
  background.
- **Decided:** login with Nextcloud's Login Flow v2: you enter the server's address and log in
  in the browser. The app gets its own app password, which you can revoke in Nextcloud's
  security settings.
- **Decided:** one account in the first version. Several accounts come later; the app is built
  so they can be added without rework.
- **Decided:** the layout of To Do on Android:
  - **a start screen** with your account at the top, the smart lists, then your lists and
    groups, and *New list* and *New group* at the bottom;
  - **a list screen** with the theme as header, the tasks, and the bar to add a task at the
    bottom;
  - **a task screen** with all fields.
- **Decided:** swipe a task to the right to add it to My Day or remove it, and to the left to
  delete it, as in To Do.
- **Decided:** what To Do on Android offers besides the app itself:
  - a **widget** on the home screen showing a list of your choice (My Day by default), with
    checkboxes and a button to add a task;
  - **sharing text to the app** from another app creates a task: the first line becomes the
    title, the rest the note;
  - **shortcuts** on the app icon: *Add a task* and *My Day*.
- **Decided:** the app asks for permission for exact alarms so reminders are on time. Without
  it, reminders can be a few minutes late, and the settings say so.

## Nextcloud integration

- **Decided:** in the first version:
  - a **dashboard widget** showing My Day;
  - **unified search**: tasks can be found with Nextcloud's search bar;
  - **cleaning up** after a deleted user (see [Users that are deleted](#users-that-are-deleted));
  - an **administration settings** page (see [Administrator settings](#administrator-settings)).
- **Decided:** the dashboard widget shows the open tasks of today's My Day in the order of My
  Day, at most seven, each with the name of its list and a star when it is starred. Clicking one
  opens it in the web client. With nothing in My Day it says *Focus on your day*. A button opens
  Minnodo. It has no checkboxes.
- **Decided:** unified search finds tasks as [Search](#search) does, in all your lists. Open
  tasks come first, by due date with those without one last; then completed tasks, the last
  completed first. Each result shows the name of its list with the due date, or *Completed*.
  Clicking one opens it in the web client. Inside Minnodo, its results come first.
- **Decided:** later: link previews and the smart picker, the Activity app, creating tasks from
  Talk or Mail, and user migration. See [Later](#later).

## Languages

- **Decided:** English (the base), Dutch and German, in the web client, the server's
  notifications and the Android app.
- **Decided:** each part keeps its translations in its own standard format: Nextcloud's `l10n`
  files for the server and web client, string resources for Android. See
  [translations.md](translations.md).
- **Decided:** the app follows the user's language in Nextcloud (web, notifications) and on the
  phone (Android).
- **Decided:** every language addresses the user informally: Dutch with *je*, German with *du*,
  and every language added later with its informal form. A user who chose formal German in
  Nextcloud sees the same informal German.

## Supported versions

- **Decided:** the Nextcloud versions that still receive maintenance when a version of Minnodo is
  released. At the start that is 34 and 35. A new Nextcloud version is supported within a few
  weeks of its release; a version that no longer gets maintenance is dropped.
- **Decided:** PHP 8.4 and later, up to the newest version that all those Nextcloud versions
  support. At the start that is 8.4 to 8.5. The lowest version goes up when PHP stops its
  security updates or a supported Nextcloud version no longer supports it.
- **Decided:** Android 12 and later.
- **Decided:** the browsers Nextcloud supports.

## Later

Not in the first version, but expected:

- importing from other task apps than Microsoft To Do;
- showing tasks in a calendar;
- more than one account in the Android app;
- push notifications (UnifiedPush), so that changes reach a closed app within seconds;
- link previews and the smart picker (Talk, Text, Collectives);
- the Activity app;
- creating a task from a message in Talk or an email in Mail;
- user migration (`user_migration`);
- your own background images for list themes, uploaded by a user or by the administrator;
- publishing in the Nextcloud App Store, once the first version is stable;
- extras that To Do does not have.

## Never

- Anything tied to Microsoft: Flagged email, Planner, Outlook, Microsoft accounts. Signing in to
  [import](#importing) from Microsoft To Do is the exception.
- Sharing with other servers (federation) and public links without an account.
- Analytics and tracking.

## Open questions

None at the moment.
