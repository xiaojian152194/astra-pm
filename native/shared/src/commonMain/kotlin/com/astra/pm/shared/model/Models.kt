package com.astra.pm.shared.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 后端统一响应包：{ code, message, data } */
@Serializable
data class ApiEnvelope<T>(
    val code: Int = 0,
    val message: String = "",
    val data: T? = null,
)

@Serializable
data class PageResponse<T>(
    val items: List<T> = emptyList(),
    val total: Int = 0,
    val page: Int = 0,
    val size: Int = 0,
)

@Serializable
data class UserDto(
    val id: Long,
    val email: String,
    val displayName: String,
    val avatarColor: String? = null,
    val title: String? = null,
    val systemAdmin: Boolean = false,
)

@Serializable
data class WorkspaceDto(
    val id: Long,
    val name: String,
    val slug: String = "",
    val description: String? = null,
    val color: String? = null,
    val role: String = "MEMBER",
    val ownerId: Long = 0,
    val memberCount: Int = 0,
)

@Serializable
data class AuthRes(
    val token: String,
    val expiresIn: Long = 0,
    val user: UserDto,
    val workspaces: List<WorkspaceDto> = emptyList(),
)

@Serializable
data class MeRes(
    val user: UserDto,
    val workspaces: List<WorkspaceDto> = emptyList(),
)

@Serializable
data class ProjectDto(
    val id: Long,
    val workspaceId: Long = 0,
    val name: String,
    @SerialName("projectKey") val key: String = "",
    val description: String? = null,
    val status: String = "ACTIVE",
    val color: String? = null,
    val ownerName: String = "",
    val taskCount: Int = 0,
    val doneCount: Int = 0,
    val progress: Int = 0,
    val memberCount: Int = 0,
)

@Serializable
data class LabelDto(
    val id: Long,
    val name: String,
    val color: String = "#4F46E5",
)

@Serializable
data class TaskDto(
    val id: Long,
    val taskKey: String = "",
    val projectId: Long = 0,
    val projectName: String = "",
    val parentId: Long? = null,
    val title: String,
    val description: String? = null,
    val status: String = "TODO",
    val priority: String = "MEDIUM",
    val type: String = "TASK",
    val assigneeId: Long? = null,
    val assigneeName: String? = null,
    val dueDate: String? = null,
    val estimateHours: Double? = null,
    val spentHours: Double? = null,
    val labels: List<LabelDto> = emptyList(),
    val childCount: Int = 0,
    val commentCount: Int = 0,
)

@Serializable
data class BoardColumn(
    val status: String,
    val count: Int = 0,
    val tasks: List<TaskDto> = emptyList(),
)

@Serializable
data class BoardRes(
    val columns: List<BoardColumn> = emptyList(),
)

@Serializable
data class DashboardOverview(
    val projectCount: Int = 0,
    val activeProjectCount: Int = 0,
    val taskCount: Int = 0,
    val openTaskCount: Int = 0,
    val doneTaskCount: Int = 0,
    val overdueCount: Int = 0,
    val dueSoonCount: Int = 0,
    val myOpenTaskCount: Int = 0,
    val memberCount: Int = 0,
    val upcoming: List<UpcomingTask> = emptyList(),
    val projects: List<ProjectSummary> = emptyList(),
)

@Serializable
data class UpcomingTask(
    val id: Long,
    val taskKey: String = "",
    val title: String,
    val projectId: Long = 0,
    val projectName: String = "",
    val dueDate: String? = null,
    val status: String = "TODO",
)

@Serializable
data class ProjectSummary(
    val id: Long,
    val name: String,
    val projectKey: String = "",
    val color: String? = null,
    val progress: Int = 0,
    val taskCount: Int = 0,
    val doneCount: Int = 0,
    val overdueCount: Int = 0,
)

@Serializable
data class CommentDto(
    val id: Long,
    val taskId: Long = 0,
    val authorId: Long = 0,
    val authorName: String = "",
    val authorColor: String? = null,
    val content: String = "",
    val createdAt: String = "",
)

@Serializable
data class TaskDetail(
    val task: TaskDto,
    val children: List<TaskDto> = emptyList(),
    val comments: List<CommentDto> = emptyList(),
)
