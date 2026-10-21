package com.gmao.gmao_backend.ai;

import com.gmao.gmao_backend.equipment.*;
import com.gmao.gmao_backend.security.CurrentUserProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EquipmentDocumentLifecycleTest {
    @Mock EquipmentDocumentRepository documents;
    @Mock EquipmentRepository equipment;
    @Mock CurrentUserProvider user;
    @Mock EquipmentDocumentRagService rag;
    @InjectMocks EquipmentDocumentService service;
    EquipmentDocument document;

    @BeforeEach
    void setup() {
        Equipment machine = new Equipment();
        machine.setId(7L);
        document = new EquipmentDocument();
        document.setId(4L);
        document.setEquipment(machine);
        when(user.requireUsineId()).thenReturn(2L);
        when(equipment.findByIdAndUsineId(7L, 2L)).thenReturn(Optional.of(machine));
        when(documents.findById(4L)).thenReturn(Optional.of(document));
    }

    @Test
    void deleteRemovesIndexBeforeDatabaseRecord() {
        service.delete(7L, 4L);
        var order = inOrder(rag, documents);
        order.verify(rag).deleteDocument(4L, 7L, 2L);
        order.verify(documents).delete(document);
    }

    @Test
    void failedIndexDeletionKeepsDatabaseRecord() {
        doThrow(new IllegalStateException("offline")).when(rag).deleteDocument(4L, 7L, 2L);
        var error = assertThrows(ResponseStatusException.class, () -> service.delete(7L, 4L));
        assertEquals(502, error.getStatusCode().value());
        verify(documents, never()).delete(any());
    }

    @Test
    void pendingJobIsRefreshedAndFailureIsReported() {
        document.setIndexJobId("job-4");
        document.setIndexStatus("EN_ATTENTE");
        when(rag.getJob("job-4")).thenReturn(new EquipmentDocumentRagService.IndexJob(
                "job-4", "ERREUR", "Indexation impossible"));
        var state = service.getIndexation(7L, 4L);
        assertEquals("ERREUR", state.status());
        assertEquals("Indexation impossible", state.error());
        verify(documents).updateJobStatus(4L, "job-4", "ERREUR", "Indexation impossible");
    }

    @Test
    void completedJobDoesNotNeedRemoteService() {
        document.setIndexJobId("job-4");
        document.setIndexStatus("TERMINE");
        assertEquals("TERMINE", service.getIndexation(7L, 4L).status());
        verifyNoInteractions(rag);
    }

    @Test
    void documentFromAnotherEquipmentCannotBeRead() {
        document.getEquipment().setId(99L);
        assertThrows(com.gmao.gmao_backend.exception.ResourceNotFoundException.class,
                () -> service.getIndexation(7L, 4L));
        verifyNoInteractions(rag);
    }
}
