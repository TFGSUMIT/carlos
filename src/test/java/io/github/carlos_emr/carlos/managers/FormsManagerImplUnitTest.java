/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.documentManager.ConvertToEdoc;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.form.util.FormTransportContainer;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.file.Path;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("FormsManagerImpl")
@Tag("unit")
@Tag("fast")
class FormsManagerImplUnitTest extends CarlosUnitTestBase {

    @Mock private SecurityInfoManager securityInfoManager;
    @Mock private EncounterFormDao encounterFormDao;
    @Mock private LoggedInInfo loggedInInfo;
    @Mock private FormTransportContainer formTransportContainer;

    private AutoCloseable mocks;
    private FormsManagerImpl manager;

    @BeforeEach
    void setUp() {
        mocks = MockitoAnnotations.openMocks(this);
        registerMock(NioFileManager.class, org.mockito.Mockito.mock(NioFileManager.class));
        registerMock(EncounterFormDao.class, encounterFormDao);
        when(encounterFormDao.findByFormName("Annual")).thenReturn(List.of(encounterForm("Annual")));
        manager = new FormsManagerImpl();
        injectDependency(manager, "securityInfoManager", securityInfoManager);
        injectDependency(manager, "encounterFormDao", encounterFormDao);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (mocks != null) {
            mocks.close();
        }
    }

    @Test
    @DisplayName("should use demographic-scoped form read privilege when listing encounter forms")
    void shouldUseDemographicScopedPrivilege_whenListingEncounterForms() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, "123")).thenReturn(true);
        when(encounterFormDao.findAll()).thenReturn(Collections.emptyList());

        assertThat(manager.getEncounterFormsbyDemographicNumber(loggedInInfo, 123, false, true)).isEmpty();

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, "123");
        verify(securityInfoManager, never()).hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, null);
    }

    @Test
    @DisplayName("should use demographic-scoped form read privilege when rendering transport container")
    void shouldUseDemographicScopedPrivilege_whenRenderingTransportContainer() {
        when(formTransportContainer.getDemographicNo()).thenReturn("123");

        assertThatThrownBy(() -> manager.renderForm(loggedInInfo, formTransportContainer))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("missing required sec object (_form)");

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, "123");
        verify(securityInfoManager, never()).hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, null);
    }

    @Test
    @DisplayName("should use patient form demographic when rendering patient form")
    void shouldUsePatientFormDemographic_whenRenderingPatientForm() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        LoggedInInfo.setLoggedInInfoIntoRequest(request, loggedInInfo);
        EctFormData.PatientForm form = new EctFormData.PatientForm("formAnnual", "Annual", 45, 123);

        assertThatThrownBy(() -> manager.renderForm(request, response, form))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("missing required sec object (_form)");

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, "123");
        verify(securityInfoManager, never()).hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, null);
    }

    @Test
    @DisplayName("should use patient form demographic instead of request demographic when rendering patient form")
    void shouldUsePatientFormDemographic_insteadOfRequestDemographic() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        LoggedInInfo.setLoggedInInfoIntoRequest(request, loggedInInfo);
        request.setParameter("demographicNo", "456");
        EctFormData.PatientForm form = new EctFormData.PatientForm("formAnnual", "Annual", 45, 123);

        assertThatThrownBy(() -> manager.renderForm(request, response, form))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("missing required sec object (_form)");

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, "123");
        verify(securityInfoManager, never()).hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, "456");
        verify(securityInfoManager, never()).hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, null);
    }

    @Test
    @DisplayName("should use request logged-in info when session context is missing")
    void shouldUseRequestLoggedInInfo_whenSessionContextMissing() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        LoggedInInfo.setLoggedInInfoIntoRequest(request, loggedInInfo);
        EctFormData.PatientForm form = new EctFormData.PatientForm("formAnnual", "Annual", 45, 123);

        assertThatThrownBy(() -> manager.renderForm(request, response, form))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("missing required sec object (_form)");

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, "123");
    }

    @Test
    @DisplayName("should allow demographic-scoped form read privilege when rendering patient form")
    void shouldAllowDemographicScopedPrivilege_whenRenderingPatientForm() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        LoggedInInfo.setLoggedInInfoIntoRequest(request, loggedInInfo);
        request.setParameter("formId", "99");
        request.setParameter("formName", "Other");
        request.setParameter("demographicNo", "999");
        EctFormData.PatientForm form = new EctFormData.PatientForm("formAnnual", "Annual", 45, 123);
        Path renderedPath = Path.of("target/form-preview.pdf");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, "123")).thenReturn(true);
        ArgumentCaptor<FormTransportContainer> formTransportCaptor = ArgumentCaptor.forClass(FormTransportContainer.class);

        try (MockedStatic<ConvertToEdoc> convertToEdocMock = mockStatic(ConvertToEdoc.class)) {
            convertToEdocMock.when(() -> ConvertToEdoc.saveAsTempPDF(any(FormTransportContainer.class)))
                    .thenReturn(renderedPath);

            assertThat(manager.renderForm(request, response, form)).isEqualTo(renderedPath);
            convertToEdocMock.verify(() -> ConvertToEdoc.saveAsTempPDF(formTransportCaptor.capture()));
        }

        assertThat(formTransportCaptor.getValue().getDemographicNo()).isEqualTo("123");
        assertThat(formTransportCaptor.getValue().getFormName()).isEqualTo("Annual");
        assertThat(formTransportCaptor.getValue().getSubject()).isEqualTo("Annual Form ID 45");
        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, "123");
        verify(securityInfoManager, never()).hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, "999");
        verify(securityInfoManager, never()).hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, null);
    }

    @Test
    @DisplayName("should use request demographic when rendering without patient form")
    void shouldUseRequestDemographic_whenRenderingWithoutPatientForm() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        LoggedInInfo.setLoggedInInfoIntoRequest(request, loggedInInfo);
        request.setParameter("demographicNo", "123");

        assertThatThrownBy(() -> manager.renderForm(request, response, null))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("missing required sec object (_form)");

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, "123");
        verify(securityInfoManager, never()).hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, null);
    }

    @Test
    @DisplayName("should use demographic-scoped form read privilege when fetching form by id")
    void shouldUseDemographicScopedPrivilege_whenFetchingFormById() {
        assertThatThrownBy(() -> manager.getFormById(loggedInInfo, 45, 123))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("missing required sec object (_form)");

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, "123");
        verify(securityInfoManager, never()).hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, null);
    }

    private EncounterForm encounterForm(String formName) {
        EncounterForm encounterForm = new EncounterForm();
        encounterForm.setFormName(formName);
        encounterForm.setFormValue("../form/formannual.jsp?demographic_no=");
        encounterForm.setFormTable("");
        return encounterForm;
    }
}
