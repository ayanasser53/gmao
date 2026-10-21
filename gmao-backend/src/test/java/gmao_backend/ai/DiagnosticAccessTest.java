package com.gmao.gmao_backend.ai;

import com.gmao.gmao_backend.config.SecurityConfig;
import com.gmao.gmao_backend.equipment.Equipment;
import com.gmao.gmao_backend.equipment.EquipmentController;
import com.gmao.gmao_backend.equipment.EquipmentDiagnosticAiService;
import com.gmao.gmao_backend.equipment.EquipmentService;
import com.gmao.gmao_backend.security.JwtService;
import com.gmao.gmao_backend.user.UserRepository;
import com.gmao.gmao_backend.usine.Usine;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;

import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(EquipmentController.class)
@Import(SecurityConfig.class)
class DiagnosticAccessTest {
    @Autowired MockMvc mvc;
    @MockitoBean EquipmentService equipmentService;
    @MockitoBean EquipmentDiagnosticAiService aiService;
    @MockitoBean JwtService jwtService;
    @MockitoBean UserRepository userRepository;

    @ParameterizedTest
    @ValueSource(strings = {"SUPERADMIN", "ADMIN", "SUPERVISOR", "TECHNICIAN"})
    void maintenanceRolesCanDiagnose(String role) throws Exception {
        Usine usine = new Usine();
        usine.setId(2L);
        Equipment equipment = new Equipment();
        equipment.setId(7L);
        equipment.setItemCode("EQ-7");
        equipment.setUsine(usine);
        when(equipmentService.getEquipmentForDiagnostic(7L)).thenReturn(equipment);
        when(aiService.diagnostiquer("panne", 2L, 7L, "EQ-7"))
                .thenReturn(Map.of("answer", "Réponse"));
        mvc.perform(post("/api/equipment/7/diagnostic").with(user("test").roles(role))
                .contentType("application/json").content("{\"question\":\"panne\"}"))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"PRODUCTION", "SERVICE_PROVIDER"})
    void otherRolesCannotDiagnose(String role) throws Exception {
        mvc.perform(post("/api/equipment/7/diagnostic").with(user("test").roles(role))
                .contentType("application/json").content("{\"question\":\"panne\"}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(aiService, equipmentService);
    }

    @Test
    void invalidQuestionRemainsBadRequestInsteadOfInternalError() throws Exception {
        mvc.perform(post("/api/equipment/7/diagnostic").with(user("test").roles("ADMIN"))
                .contentType("application/json").content("{\"question\":\" \"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(aiService, equipmentService);
    }
}
