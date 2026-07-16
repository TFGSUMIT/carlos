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
package io.github.carlos_emr.carlos.documentManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.commn.dao.ConsultDocsDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDocsDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMUtil;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.DocumentManager;
import io.github.carlos_emr.carlos.managers.EformDataManager;
import io.github.carlos_emr.carlos.managers.FormsManager;
import io.github.carlos_emr.carlos.managers.LabManager;
import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

@DisplayName("DocumentAttachmentManagerImpl")
@Tag("unit")
class DocumentAttachmentManagerImplUnitTest extends CarlosUnitTestBase {

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private LoggedInInfo loggedInInfo;
    private LabManager labManager;
    private ConsultDocsDao consultDocsDao;
    private ConsultationRequestDao consultationRequestDao;
    private ConsultationManager consultationManager;
    private DocumentManager documentManager;
    private EformDataManager eformDataManager;
    private FormsManager formsManager;
    private NioFileManager nioFileManager;
    private SecurityInfoManager securityInfoManager;
    private DocumentAttachmentManagerImpl manager;
    private Path basePdf;
    private Path outputPdf;

    @BeforeEach
    void setUp() throws Exception {
        request = new MockHttpServletRequest("POST", "/encounter/RequestConsultation");
        response = new MockHttpServletResponse();
        loggedInInfo = mock(LoggedInInfo.class);
        labManager = mock(LabManager.class);
        consultDocsDao = mock(ConsultDocsDao.class);
        consultationRequestDao = mock(ConsultationRequestDao.class);
        consultationManager = mock(ConsultationManager.class);
        documentManager = mock(DocumentManager.class);
        eformDataManager = mock(EformDataManager.class);
        formsManager = mock(FormsManager.class);
        nioFileManager = mock(NioFileManager.class);
        securityInfoManager = mock(SecurityInfoManager.class);

        registerMock(PatientLabRoutingDao.class, mock(PatientLabRoutingDao.class));
        registerMock(ProviderLabRoutingDao.class, mock(ProviderLabRoutingDao.class));
        registerMock(QueueDocumentLinkDao.class, mock(QueueDocumentLinkDao.class));
        registerMock(SecurityInfoManager.class, securityInfoManager);

        manager = new DocumentAttachmentManagerImpl(labManager);
        ReflectionTestUtils.setField(manager, "consultDocsDao", consultDocsDao);
        ReflectionTestUtils.setField(manager, "consultationRequestDao", consultationRequestDao);
        ReflectionTestUtils.setField(manager, "eFormDocsDao", mock(EFormDocsDao.class));
        ReflectionTestUtils.setField(manager, "consultationManager", consultationManager);
        ReflectionTestUtils.setField(manager, "documentManager", documentManager);
        ReflectionTestUtils.setField(manager, "eformDataManager", eformDataManager);
        ReflectionTestUtils.setField(manager, "formsManager", formsManager);
        ReflectionTestUtils.setField(manager, "nioFileManager", nioFileManager);
        ReflectionTestUtils.setField(manager, "securityInfoManager", securityInfoManager);

        basePdf = createPdf("consult-base");
        outputPdf = createPdf("consult-output");

        ConsultationRequest consultationRequest = new ConsultationRequest();
        consultationRequest.setDemographicId(1);
        when(consultationRequestDao.find(9)).thenReturn(consultationRequest);
        when(consultationManager.renderConsultationForm(request)).thenReturn(basePdf);
        when(consultationManager.getAttachedEForms("9")).thenReturn(List.of());
        when(consultationManager.getAttachedHRMDocuments(loggedInInfo, "1", "9"))
                .thenReturn(new ArrayList<HashMap<String, ? extends Object>>());
        when(consultationManager.getAttachedForms(loggedInInfo, 9, 1)).thenReturn(List.<EctFormData.PatientForm>of());
        when(nioFileManager.saveTempFile(anyString(), any(ByteArrayOutputStream.class))).thenReturn(outputPdf);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (basePdf != null) {
            Files.deleteIfExists(basePdf);
        }
        if (outputPdf != null) {
            Files.deleteIfExists(outputPdf);
        }
    }

    @Test
    @DisplayName("coerces request attributes before resolving the consultation patient")
    void shouldCoerceRequestAttributes_whenRenderingConsultationWithAttachments() throws Exception {
        request.setAttribute("reqId", Integer.valueOf(9));
        request.setAttribute("demographicId", Integer.valueOf(999));

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
                MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class);
                MockedConstruction<CommonLabResultData> commonLabResultDataMock = mockCommonLabResultData(List.of())) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            eDocUtilMock.when(() -> EDocUtil.listDocs(loggedInInfo, "1", "9", EDocUtil.ATTACHED))
                    .thenReturn(new ArrayList<>());

            Path result = manager.renderConsultationFormWithAttachments(request, response);

            assertThat(result).isEqualTo(outputPdf);
            assertThat(request.getAttribute("demographicId")).isEqualTo("1");
            assertThat(commonLabResultDataMock.constructed()).hasSize(1);
        }
    }

    @Test
    @DisplayName("uses the persisted consultation demographic when the request attribute does not match")
    void shouldUsePersistedConsultationDemographic_whenRequestAttributeDoesNotMatch() throws Exception {
        request.setAttribute("reqId", "9");
        request.setAttribute("demographicId", "999");

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
                MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class);
                MockedConstruction<CommonLabResultData> commonLabResultDataMock = mockCommonLabResultData(List.of())) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            eDocUtilMock.when(() -> EDocUtil.listDocs(loggedInInfo, "1", "9", EDocUtil.ATTACHED))
                    .thenReturn(new ArrayList<>());

            Path result = manager.renderConsultationFormWithAttachments(request, response);

            assertThat(result).isEqualTo(outputPdf);
            assertThat(request.getAttribute("demographicId")).isEqualTo("1");
            verify(consultationRequestDao).find(9);
            verify(consultationManager).getAttachedForms(loggedInInfo, 9, 1);
            assertThat(commonLabResultDataMock.constructed()).hasSize(1);
        }
    }

    @Test
    @DisplayName("uses the persisted eForm demographic when saving eForm attachments")
    void shouldUsePersistedEFormDemographic_whenSavingEFormAttachmentsAsEDoc() throws Exception {
        request.setAttribute("fdid", "77");
        request.setAttribute("demographicId", "999");
        EFormData eFormData = new EFormData();
        eFormData.setId(77);
        eFormData.setDemographicId(1);
        when(eformDataManager.findByFdid(loggedInInfo, 77)).thenReturn(eFormData);
        when(eformDataManager.createEformPDF(loggedInInfo, 77)).thenReturn(basePdf);
        when(eformDataManager.getHRMDocumentsAttachedToEForm(loggedInInfo, "77", "1"))
                .thenReturn(new ArrayList<HashMap<String, ? extends Object>>());
        when(eformDataManager.getFormsAttachedToEForm(loggedInInfo, "77", "1")).thenReturn(List.of());
        when(eformDataManager.saveEFormWithAttachmentsAsEDoc(loggedInInfo, "77", "1", outputPdf)).thenReturn(321);

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
                MockedStatic<EFormUtil> eFormUtilMock = mockStatic(EFormUtil.class);
                MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class);
                MockedConstruction<CommonLabResultData> ignoredLabs = mockConstruction(CommonLabResultData.class,
                        (mock, context) -> when(mock.populateLabResultsDataEForm(loggedInInfo, "1", "77", CommonLabResultData.ATTACHED))
                                .thenReturn(new ArrayList<>()))) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            eFormUtilMock.when(() -> EFormUtil.listPatientEformsCurrentAttachedToEForm("77"))
                    .thenReturn(List.of());
            eDocUtilMock.when(() -> EDocUtil.listDocsAttachedToEForm(loggedInInfo, "1", "77", EDocUtil.ATTACHED))
                    .thenReturn(new ArrayList<>());

            Integer documentId = manager.saveEFormAsEDoc(request, response);

            assertThat(documentId).isEqualTo(321);
            assertThat(request.getAttribute("demographicId")).isEqualTo("1");
            verify(eformDataManager).getHRMDocumentsAttachedToEForm(loggedInInfo, "77", "1");
            verify(eformDataManager).getFormsAttachedToEForm(loggedInInfo, "77", "1");
            verify(eformDataManager).saveEFormWithAttachmentsAsEDoc(loggedInInfo, "77", "1", outputPdf);
        }
    }

    @Test
    @DisplayName("throws PDFGenerationException for missing eForm after broad read passes")
    void shouldThrowPdfGenerationException_whenEFormFdidIsMissing() throws Exception {
        request.setAttribute("fdid", "77");
        request.setAttribute("demographicId", "999");
        when(eformDataManager.findByFdid(loggedInInfo, 77)).thenReturn(null);

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class)) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);

            assertThatThrownBy(() -> manager.saveEFormAsEDoc(request, response))
                    .isInstanceOf(PDFGenerationException.class)
                    .hasMessageContaining("EForm could not be loaded for PDF generation");

            verify(eformDataManager, never()).createEformPDF(loggedInInfo, 77);
        }
    }

    @Test
    @DisplayName("warns and skips malformed lab segment ids")
    void shouldWarnAndSkipLab_whenSegmentIdIsMalformed() throws Exception {
        LabResultData malformedLab = new LabResultData();
        malformedLab.setSegmentID("BAD");
        request.setAttribute("reqId", "9");
        request.setAttribute("demographicId", "1");

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
                MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class);
                MockedConstruction<CommonLabResultData> ignored = mockCommonLabResultData(List.of(malformedLab))) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            eDocUtilMock.when(() -> EDocUtil.listDocs(loggedInInfo, "1", "9", EDocUtil.ATTACHED))
                    .thenReturn(new ArrayList<>());

            Path result = manager.renderConsultationFormWithAttachments(request, response);

            assertThat(result).isEqualTo(outputPdf);
            assertThat(request.getAttribute(DocumentAttachmentManager.ATTACHMENT_WARNINGS_ATTRIBUTE))
                    .asList()
                    .containsExactly("Lab attachment BAD is unavailable and was not included.");
            verify(labManager, never()).renderLab(any(LoggedInInfo.class), any());
        }
    }

    @Test
    @DisplayName("fails when the primary consultation PDF is unavailable")
    void shouldFail_whenPrimaryConsultationPdfUnavailable() throws Exception {
        request.setAttribute("reqId", "9");
        request.setAttribute("demographicId", "1");
        Files.deleteIfExists(basePdf);

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
                MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class);
                MockedConstruction<CommonLabResultData> ignored = mockCommonLabResultData(List.of())) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            eDocUtilMock.when(() -> EDocUtil.listDocs(loggedInInfo, "1", "9", EDocUtil.ATTACHED))
                    .thenReturn(new ArrayList<>());

            assertThatThrownBy(() -> manager.renderConsultationFormWithAttachments(request, response))
                    .isInstanceOf(PDFGenerationException.class)
                    .hasMessageContaining("primary consultation form PDF");

            verify(nioFileManager, never()).saveTempFile(anyString(), any(ByteArrayOutputStream.class));
        }
    }

    @Test
    @DisplayName("warns for unavailable consultdoc rows filtered before rendering")
    void shouldWarnForUnavailableConsultDocs_whenRowsAreFilteredBeforeRendering() throws Exception {
        request.setAttribute("reqId", "9");
        request.setAttribute("demographicId", "1");
        when(consultDocsDao.findUnavailableActiveConsultAttachments(9))
                .thenReturn(List.of(
                        consultDoc(80, "D"),
                        consultDoc(915, "E"),
                        consultDoc(20, "L")));

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
                MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class);
                MockedConstruction<CommonLabResultData> ignored = mockCommonLabResultData(List.of())) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            eDocUtilMock.when(() -> EDocUtil.listDocs(loggedInInfo, "1", "9", EDocUtil.ATTACHED))
                    .thenReturn(new ArrayList<>());

            Path result = manager.renderConsultationFormWithAttachments(request, response);

            assertThat(result).isEqualTo(outputPdf);
            assertThat(request.getAttribute(DocumentAttachmentManager.ATTACHMENT_WARNINGS_ATTRIBUTE))
                    .asList()
                    .containsExactly(
                            "Document attachment 80 is unavailable and was not included.",
                            "eForm attachment 915 is unavailable and was not included.",
                            "Lab attachment 20 is unavailable and was not included.");
            verify(consultDocsDao).findUnavailableActiveConsultAttachments(9);
        }
    }

    @Test
    @DisplayName("warns and skips form attachments that cannot be rendered")
    void shouldWarnAndSkipForm_whenFormRenderingFails() throws Exception {
        request.setAttribute("reqId", "9");
        request.setAttribute("demographicId", "1");
        EctFormData.PatientForm form = new EctFormData.PatientForm("Annual", 3, 1, null, null);
        when(consultationManager.getAttachedForms(loggedInInfo, 9, 1)).thenReturn(List.of(form));
        when(formsManager.renderForm(request, response, form))
                .thenThrow(new PDFGenerationException("form route unavailable"));

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
                MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class);
                MockedConstruction<CommonLabResultData> ignored = mockCommonLabResultData(List.of())) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            eDocUtilMock.when(() -> EDocUtil.listDocs(loggedInInfo, "1", "9", EDocUtil.ATTACHED))
                    .thenReturn(new ArrayList<>());

            Path result = manager.renderConsultationFormWithAttachments(request, response);

            assertThat(result).isEqualTo(outputPdf);
            assertThat(request.getAttribute(DocumentAttachmentManager.ATTACHMENT_WARNINGS_ATTRIBUTE))
                    .asList()
                    .containsExactly("Form attachment 3 is unavailable and was not included.");
            verify(formsManager).renderForm(request, response, form);
        }
    }

    @Test
    @DisplayName("renders HRM attachments when id metadata is a numeric string")
    void shouldRenderHrmAttachment_whenIdMetadataIsNumericString() throws Exception {
        request.setAttribute("reqId", "9");
        request.setAttribute("demographicId", "1");
        Path hrmPdf = createPdf("hrm-attachment");
        HashMap<String, Object> hrm = new HashMap<>();
        hrm.put("id", "43");
        ArrayList<HashMap<String, ? extends Object>> hrms = new ArrayList<>();
        hrms.add(hrm);
        when(consultationManager.getAttachedHRMDocuments(loggedInInfo, "1", "9")).thenReturn(hrms);

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
                MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class);
                MockedStatic<HRMUtil> hrmUtilMock = mockStatic(HRMUtil.class);
                MockedConstruction<CommonLabResultData> ignored = mockCommonLabResultData(List.of())) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            eDocUtilMock.when(() -> EDocUtil.listDocs(loggedInInfo, "1", "9", EDocUtil.ATTACHED))
                    .thenReturn(new ArrayList<>());
            hrmUtilMock.when(() -> HRMUtil.renderHRM(loggedInInfo, 43)).thenReturn(hrmPdf);

            Path result = manager.renderConsultationFormWithAttachments(request, response);

            assertThat(result).isEqualTo(outputPdf);
            assertThat(request.getAttribute(DocumentAttachmentManager.ATTACHMENT_WARNINGS_ATTRIBUTE))
                    .asList()
                    .isEmpty();
            hrmUtilMock.verify(() -> HRMUtil.renderHRM(loggedInInfo, 43));
        } finally {
            Files.deleteIfExists(hrmPdf);
        }
    }

    @Test
    @DisplayName("warns and skips form rendering when AJAX preview suppresses legacy form actions")
    void shouldWarnAndSkipFormRendering_whenAjaxPreviewSuppressesLegacyFormActions() throws Exception {
        request.setAttribute("reqId", "9");
        request.setAttribute("demographicId", "1");
        request.setAttribute(DocumentAttachmentManager.SKIP_FORM_ATTACHMENT_RENDERING_ATTRIBUTE, Boolean.TRUE);
        EctFormData.PatientForm form = new EctFormData.PatientForm("Annual", 3, 1, null, null);
        when(consultationManager.getAttachedForms(loggedInInfo, 9, 1)).thenReturn(List.of(form));

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
                MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class);
                MockedConstruction<CommonLabResultData> ignored = mockCommonLabResultData(List.of())) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            eDocUtilMock.when(() -> EDocUtil.listDocs(loggedInInfo, "1", "9", EDocUtil.ATTACHED))
                    .thenReturn(new ArrayList<>());

            Path result = manager.renderConsultationFormWithAttachments(request, response);

            assertThat(result).isEqualTo(outputPdf);
            assertThat(request.getAttribute(DocumentAttachmentManager.ATTACHMENT_WARNINGS_ATTRIBUTE))
                    .asList()
                    .containsExactly("Form attachment 3 is unavailable and was not included.");
            verify(formsManager, never()).renderForm(request, response, form);
        }
    }

    private MockedConstruction<CommonLabResultData> mockCommonLabResultData(List<LabResultData> labs) {
        return mockConstruction(CommonLabResultData.class,
                (mock, context) -> when(mock.populateLabResultsData(any(LoggedInInfo.class), anyString(), anyString(), eq(true)))
                        .thenReturn(new ArrayList<>(labs)));
    }

    private Path createPdf(String prefix) throws Exception {
        Path path = Files.createTempFile(prefix, ".pdf");
        try (PDDocument document = new PDDocument()) {
            document.addPage(new PDPage(PDRectangle.LETTER));
            document.save(path.toFile());
        }
        return path;
    }

    private io.github.carlos_emr.carlos.commn.model.ConsultDocs consultDoc(int documentNo, String docType) {
        io.github.carlos_emr.carlos.commn.model.ConsultDocs consultDoc = new io.github.carlos_emr.carlos.commn.model.ConsultDocs();
        consultDoc.setDocumentNo(documentNo);
        consultDoc.setDocType(docType);
        return consultDoc;
    }
}
