package com.studymind.backend.quiz.entity

import com.studymind.backend.document.entity.Document
import com.studymind.backend.quiz.enums.QuizQuestionType
import jakarta.persistence.*
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import java.util.UUID

@Entity
@Table(
    name = "quiz_questions",
    uniqueConstraints = [
        UniqueConstraint(
            name = "uk_quiz_questions_order",
            columnNames = ["quiz_id", "question_order"]
        )
    ],
    indexes = [
        Index(name = "idx_quiz_questions_quiz", columnList = "quiz_id")
    ],
    check = [
        CheckConstraint(name = "ck_quiz_questions_order", constraint = "question_order >= 1"),
        CheckConstraint(name = "ck_quiz_questions_correct_index", constraint = "correct_option_index >= 0")
    ]
)
class QuizQuestion(
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    var id: UUID? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
        name = "quiz_id",
        nullable = false,
        updatable = false,
        foreignKey = ForeignKey(name = "fk_quiz_questions_quiz")
    )
    @OnDelete(action = OnDeleteAction.CASCADE)
    var quiz: Quiz,

    @Column(name = "question_order", nullable = false)
    var questionOrder: Int,

    @Enumerated(EnumType.STRING)
    @Column(name = "question_type", nullable = false, length = 20)
    var questionType: QuizQuestionType = QuizQuestionType.MCQ,

    @Column(name = "question_text", nullable = false, columnDefinition = "TEXT")
    var questionText: String,

    @Column(name = "options_json", nullable = false, columnDefinition = "TEXT")
    var optionsJson: String,

    @Column(name = "correct_option_index", nullable = false)
    var correctOptionIndex: Int,

    @Column(name = "explanation", nullable = false, columnDefinition = "TEXT")
    var explanation: String,

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(
        name = "source_document_id",
        nullable = true,
        foreignKey = ForeignKey(name = "fk_quiz_questions_source_doc")
    )
    @OnDelete(action = OnDeleteAction.SET_NULL)
    var sourceDocument: Document? = null,

    @Column(name = "source_document_name", nullable = true, length = 255)
    var sourceDocumentName: String? = null,

    @Column(name = "source_page_number", nullable = true)
    var sourcePageNumber: Int? = null,

    @Column(name = "source_excerpt", nullable = true, columnDefinition = "TEXT")
    var sourceExcerpt: String? = null
)
