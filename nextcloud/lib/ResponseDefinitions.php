<?php

declare(strict_types=1);

namespace OCA\Minnodo;

/**
 * The shapes of the API, for Psalm and for openapi.json. See docs/api.md.
 *
 * @psalm-type MinnodoError = array{
 *     error: 'invalid'|'defaultList'|'forbidden'|'notFound'|'tooLarge'|'quotaExceeded'|'notSignedIn'|'sourceBusy'|'sourceFailed',
 *     message: string,
 * }
 *
 * @psalm-type MinnodoList = array{
 *     id: string,
 *     ownerId: string,
 *     name: string,
 *     theme: string,
 *     isDefault: bool,
 *     inviteToken: ?string,
 *     createdAt: string,
 *     seq: int,
 *     deletedAt: ?string,
 * }
 *
 * @psalm-type MinnodoMember = array{
 *     id: string,
 *     listId: string,
 *     type: 'user'|'group',
 *     principal: string,
 *     displayName: string,
 *     state: 'member'|'left',
 *     addedBy: string,
 *     createdAt: string,
 *     seq: int,
 *     deletedAt: ?string,
 * }
 *
 * @psalm-type MinnodoAccess = array{
 *     listId: string,
 *     role: 'owner'|'member',
 *     granted: bool,
 *     seq: int,
 * }
 *
 * @psalm-type MinnodoSortBy = 'manual'|'importance'|'dueDate'|'myDay'|'title'|'createdAt'
 *
 * @psalm-type MinnodoListPref = array{
 *     listId: string,
 *     groupId: ?string,
 *     position: ?string,
 *     sortBy: MinnodoSortBy,
 *     sortReversed: bool,
 *     showCompleted: bool,
 *     seq: int,
 * }
 *
 * @psalm-type MinnodoListGroup = array{
 *     id: string,
 *     name: string,
 *     position: string,
 *     seq: int,
 *     deletedAt: ?string,
 * }
 *
 * @psalm-type MinnodoRepeat = array{
 *     frequency: 'daily'|'weekly'|'monthly'|'yearly',
 *     interval: int,
 *     weekdays?: list<'mo'|'tu'|'we'|'th'|'fr'|'sa'|'su'>,
 *     weekStart?: 'mo'|'tu'|'we'|'th'|'fr'|'sa'|'su',
 * }
 *
 * @psalm-type MinnodoTask = array{
 *     id: string,
 *     listId: string,
 *     title: string,
 *     note: string,
 *     important: bool,
 *     dueDate: ?string,
 *     repeat: ?MinnodoRepeat,
 *     categories: list<string>,
 *     assigneeId: ?string,
 *     position: string,
 *     completedAt: ?string,
 *     completedBy: ?string,
 *     previousId: ?string,
 *     createdAt: string,
 *     createdBy: string,
 *     seq: int,
 *     deletedAt: ?string,
 * }
 *
 * @psalm-type MinnodoStep = array{
 *     id: string,
 *     taskId: string,
 *     title: string,
 *     done: bool,
 *     position: string,
 *     seq: int,
 *     deletedAt: ?string,
 * }
 *
 * @psalm-type MinnodoAttachment = array{
 *     id: string,
 *     taskId: string,
 *     name: string,
 *     mimeType: string,
 *     size: int,
 *     uploadedBy: string,
 *     createdAt: string,
 *     seq: int,
 *     deletedAt: ?string,
 * }
 *
 * @psalm-type MinnodoTaskPref = array{
 *     taskId: string,
 *     myDayDate: ?string,
 *     myDayPosition: ?string,
 *     reminderAt: ?string,
 *     reminderTimeZone: ?string,
 *     seq: int,
 * }
 *
 * @psalm-type MinnodoCategory = array{
 *     id: string,
 *     name: string,
 *     color: string,
 *     seq: int,
 *     deletedAt: ?string,
 * }
 *
 * @psalm-type MinnodoSetting = array{
 *     key: string,
 *     value: bool|MinnodoSortBy,
 *     seq: int,
 * }
 *
 * @psalm-type MinnodoPerson = array{
 *     id: string,
 *     displayName: string,
 * }
 *
 * @psalm-type MinnodoEvent = array{
 *     id: string,
 *     type: 'memberJoined'|'listShared'|'taskAdded'|'taskCompleted'|'taskUncompleted'|'taskDeleted'|'taskAssigned',
 *     listId: string,
 *     taskId: ?string,
 *     taskTitle: ?string,
 *     actorId: string,
 *     createdAt: string,
 *     seq: int,
 * }
 *
 * @psalm-type MinnodoTaskMove = array{
 *     taskId: string,
 *     fromListId: string,
 *     seq: int,
 * }
 *
 * @psalm-type MinnodoChanges = array{
 *     cursor: string,
 *     hasMore: bool,
 *     resyncRequired: bool,
 *     serverTime: string,
 *     firstDayOfWeek: int<0, 6>,
 *     lists: list<MinnodoList>,
 *     members: list<MinnodoMember>,
 *     access: list<MinnodoAccess>,
 *     listPrefs: list<MinnodoListPref>,
 *     listGroups: list<MinnodoListGroup>,
 *     tasks: list<MinnodoTask>,
 *     steps: list<MinnodoStep>,
 *     attachments: list<MinnodoAttachment>,
 *     taskPrefs: list<MinnodoTaskPref>,
 *     categories: list<MinnodoCategory>,
 *     settings: list<MinnodoSetting>,
 *     events: list<MinnodoEvent>,
 *     taskMoves: list<MinnodoTaskMove>,
 *     people: list<MinnodoPerson>,
 * }
 *
 * @psalm-type MinnodoSnapshot = array{
 *     serverTime: string,
 *     lists: list<MinnodoList>,
 *     members: list<MinnodoMember>,
 *     listPrefs: list<MinnodoListPref>,
 *     tasks: list<MinnodoTask>,
 *     steps: list<MinnodoStep>,
 *     attachments: list<MinnodoAttachment>,
 *     taskPrefs: list<MinnodoTaskPref>,
 *     people: list<MinnodoPerson>,
 * }
 *
 * @psalm-type MinnodoSharee = array{
 *     type: 'user'|'group',
 *     id: string,
 *     displayName: string,
 * }
 *
 * @psalm-type MinnodoListUser = array{
 *     id: string,
 *     displayName: string,
 *     role: 'owner'|'member',
 * }
 *
 * @psalm-type MinnodoInviteLink = array{
 *     token: string,
 *     url: string,
 * }
 *
 * @psalm-type MinnodoInvite = array{
 *     listId: string,
 *     name: string,
 *     ownerId: string,
 *     ownerName: string,
 *     memberCount: int,
 *     isMember: bool,
 * }
 *
 * @psalm-type MinnodoJoined = array{
 *     listId: string,
 * }
 *
 * @psalm-type MinnodoMutation = array{
 *     type: string,
 *     op: 'upsert'|'delete',
 *     id: string,
 *     clock: int,
 *     fields?: array<string, mixed>,
 * }
 *
 * @psalm-type MinnodoMutationResult = array{
 *     status: 'applied'|'ignored'|'rejected',
 *     reason?: 'forbidden'|'notFound'|'invalid'|'limit',
 * }
 *
 * @psalm-type MinnodoMutationResults = array{
 *     serverTime: string,
 *     results: list<MinnodoMutationResult>,
 * }
 *
 * @psalm-type MinnodoCapabilities = array{
 *     version: string,
 *     apiVersion: int,
 *     pollInterval: int,
 *     maxAttachmentSize: int,
 * }
 *
 * @psalm-type MinnodoAdminSettings = array{
 *     pollInterval: int,
 *     maxAttachmentSize: int,
 *     attachmentQuota: ?int,
 *     microsoftClientId: ?string,
 *     phpUploadLimit: ?int,
 *     backgroundJobsMode: string,
 * }
 *
 * @psalm-type MinnodoImportSource = array{
 *     id: string,
 *     name: string,
 * }
 *
 * @psalm-type MinnodoImportCode = array{
 *     code: string,
 *     url: string,
 *     interval: int,
 * }
 *
 * @psalm-type MinnodoImportSignIn = array{
 *     status: 'waiting'|'signedIn'|'declined'|'expired',
 *     interval: int,
 * }
 *
 * @psalm-type MinnodoImportList = array{
 *     id: string,
 *     name: string,
 *     isDefault: bool,
 * }
 *
 * @psalm-type MinnodoImportedList = array{
 *     listId: string,
 * }
 *
 * @psalm-type MinnodoImportedTasks = array{
 *     imported: int,
 *     skipped: int,
 *     withFiles: list<string>,
 *     cursor: ?string,
 * }
 *
 * @psalm-type MinnodoImportedFiles = array{
 *     imported: int,
 *     skipped: list<string>,
 * }
 *
 * @psalm-suppress UnusedClass It only holds the types, which the other classes import.
 */
final class ResponseDefinitions {
}
