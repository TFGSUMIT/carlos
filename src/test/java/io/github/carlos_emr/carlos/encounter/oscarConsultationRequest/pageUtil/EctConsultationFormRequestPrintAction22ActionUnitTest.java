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
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;

import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.form.util.FormTransportContainer;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMPDFCreator;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.FaxManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.util.ConcatPDF;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.apache.struts2.ServletActionContext;
import org.apache.struts2.ActionSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.openpdf.text.DocumentException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.springframework.test.util.ReflectionTestUtils;

@DisplayName("EctConsultationFormRequestPrintAction22Action")
@Tag("unit")
class EctConsultationFormRequestPrintAction22ActionUnitTest extends CarlosUnitTestBase {
    private static final byte[] PDF_BYTES = {
            '%', 'P', 'D', 'F', '-', '1', '.', '4', 0x0A,
            '%', 'C', 'A', 'R', 'L', 'O', 'S', ' ', 't', 'e', 's', 't', ' ',
            'c', 'o', 'n', 's', 'u', 'l', 't', ' ', 'P', 'D', 'F', 0x0A
    };

    @TempDir
    private Path tempDir;

    private MockedStatic<ServletActionContext> servletActionContextMock;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private FaxManager originalFaxManager;
    private FaxManager faxManager;
    private SecurityInfoManager securityInfoManager;
    private ConsultationManager consultationManager;
    private ConsultationRequestDao consultationRequestDao;
    private EctConsultationFormRequestPrintAction22Action action;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();

        servletActionContextMock = mockStatic(ServletActionContext.class);
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);

        securityInfoManager = mock(SecurityInfoManager.class);
        consultationManager = mock(ConsultationManager.class);
        consultationRequestDao = mock(ConsultationRequestDao.class);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(ConsultationManager.class, consultationManager);
        registerMock(ConsultationRequestDao.class, consultationRequestDao);
        EncounterFormDao encounterFormDao = mock(EncounterFormDao.class);
        registerMock(EncounterFormDao.class, encounterFormDao);
        registerMock(PatientLabRoutingDao.class, mock(PatientLabRoutingDao.class));
        registerMock(ProviderLabRoutingDao.class, mock(ProviderLabRoutingDao.class));
        registerMock(QueueDocumentLinkDao.class, mock(QueueDocumentLinkDao.class));
        when(encounterFormDao.findByFormName("Annual Review & Care+"))
                .thenReturn(List.of(encounterForm("Annual Review & Care+")));
        faxManager = mock(FaxManager.class);
        registerMock(FaxManager.class, faxManager);

        action = new EctConsultationFormRequestPrintAction22Action();
        originalFaxManager = (FaxManager) ReflectionTestUtils.getField(
                EctConsultationFormRequestPrintAction22Action.class, "faxManager");
        ReflectionTestUtils.setField(EctConsultationFormRequestPrintAction22Action.class, "faxManager", faxManager);
    }

    @AfterEach
    void tearDown() {
        ReflectionTestUtils.setField(EctConsultationFormRequestPrintAction22Action.class, "faxManager", originalFaxManager);
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
    }

    @Test
    @DisplayName("should append the validated PDF file path when the attachment is readable")
    void shouldAppendValidatedPdfPath_whenDocumentReadable() throws Exception {
        Path pdfPath = Files.write(tempDir.resolve("consult-attachment.pdf"), "%PDF-1.4".getBytes(StandardCharsets.US_ASCII));
        EDoc doc = printableDocument("42", pdfPath.getFileName().toString(), "application/pdf");
        ArrayList<Object> attachments = new ArrayList<>();
        ArrayList<InputStream> streams = new ArrayList<>();

        appendDocumentAttachments(attachments, streams, List.of(doc));

        assertThat(attachments).containsExactly(pdfPath.toFile().getPath());
        assertThat(streams).isEmpty();
    }

    @Test
    @DisplayName("should reject document paths outside the configured attachment directory")
    void shouldRejectTraversalDocumentPath_whenAppendingAttachments() {
        EDoc doc = printableDocument("43", "../outside.pdf", "application/pdf");
        ArrayList<Object> attachments = new ArrayList<>();
        ArrayList<InputStream> streams = new ArrayList<>();
        List<EDoc> docs = List.of(doc);

        assertThatThrownBy(() -> appendDocumentAttachments(attachments, streams, docs))
                .isInstanceOf(SecurityException.class);
        assertThat(attachments).isEmpty();
        assertThat(streams).isEmpty();
    }

    @Test
    @DisplayName("should skip malformed image documents instead of failing the print package")
    void shouldSkipMalformedImageDocument_whenAppendingAttachments() throws Exception {
        Path imagePath = Files.write(tempDir.resolve("bad-image.png"), new byte[]{1, 2, 3});
        EDoc doc = printableDocument("44", imagePath.getFileName().toString(), "image/png");
        ArrayList<Object> attachments = new ArrayList<>();
        ArrayList<InputStream> streams = new ArrayList<>();

        try (MockedConstruction<ImagePDFCreator> mockedImages = mockConstruction(ImagePDFCreator.class,
                (mock, context) -> doThrow(new DocumentException("bad image")).when(mock).printPdf())) {
            appendDocumentAttachments(attachments, streams, List.of(doc));

            assertThat(attachments).isEmpty();
            assertThat(streams).isEmpty();
            assertThat(request.getAttribute("imagePath")).isEqualTo(imagePath.toFile().getPath());
            assertThat(mockedImages.constructed()).hasSize(1);
        }
    }

    @Test
    @DisplayName("should log missing rendered PDF when fax attachment path is null")
    void shouldLogMissingRenderedPdf_whenFaxAttachmentPathNull() {
        ArrayList<Object> attachments = new ArrayList<>();
        ArrayList<InputStream> streams = new ArrayList<>();

        try (LogCapture capture = LogCapture.forLogger(EctConsultationFormRequestPrintAction22Action.class)) {
            addRenderedFaxAttachment(attachments, streams, null);

            assertThat(attachments).isEmpty();
            assertThat(streams).isEmpty();
            assertThat(String.join("\n", capture.messages()))
                    .contains("missing rendered PDF")
                    .doesNotContain("unreadable temporary PDF");
        }
    }

    @Test
    @DisplayName("should log unreadable temporary PDF when fax attachment path is missing")
    void shouldLogUnreadableTemporaryPdf_whenFaxAttachmentPathMissing() {
        ArrayList<Object> attachments = new ArrayList<>();
        ArrayList<InputStream> streams = new ArrayList<>();

        try (LogCapture capture = LogCapture.forLogger(EctConsultationFormRequestPrintAction22Action.class)) {
            addRenderedFaxAttachment(attachments, streams, tempDir.resolve("missing.pdf"));

            assertThat(attachments).isEmpty();
            assertThat(streams).isEmpty();
            assertThat(String.join("\n", capture.messages()))
                    .contains("unreadable temporary PDF")
                    .doesNotContain("missing rendered PDF");
        }
    }

    @Test
    @DisplayName("should delete unreadable rendered fax attachment when skipped")
    void shouldDeleteUnreadableRenderedFaxAttachment_whenSkipped() throws Exception {
        Path pdfPath = tempDir.resolve("unreadable-rendered-form.pdf");
        try {
            Files.createSymbolicLink(pdfPath, tempDir.resolve("missing-rendered-target.pdf"));
        } catch (UnsupportedOperationException | SecurityException | IOException e) {
            assumeTrue(false, "Symbolic links are unavailable: " + e.getMessage());
        }
        assumeTrue(Files.exists(pdfPath, LinkOption.NOFOLLOW_LINKS));
        assumeTrue(!Files.isReadable(pdfPath), "Broken symlink is readable on this platform");
        ArrayList<Object> attachments = new ArrayList<>();
        ArrayList<InputStream> streams = new ArrayList<>();

        addRenderedFaxAttachment(attachments, streams, pdfPath);

        assertThat(attachments).isEmpty();
        assertThat(streams).isEmpty();
        assertThat(Files.exists(pdfPath, LinkOption.NOFOLLOW_LINKS)).isFalse();
    }

    @Test
    @DisplayName("should delete rendered fax attachment when concatenation stream closes")
    void shouldDeleteRenderedFaxAttachment_whenStreamClosed() throws Exception {
        Path pdfPath = Files.write(tempDir.resolve("rendered-form.pdf"), "%PDF-1.4".getBytes(StandardCharsets.US_ASCII));
        ArrayList<Object> attachments = new ArrayList<>();
        ArrayList<InputStream> streams = new ArrayList<>();

        addRenderedFaxAttachment(attachments, streams, pdfPath);
        assertThat(Files.exists(pdfPath)).isTrue();

        for (InputStream stream : streams) {
            stream.close();
        }

        assertThat(attachments).hasSize(1);
        assertThat(Files.exists(pdfPath)).isFalse();
    }

    @Test
    @DisplayName("should URL encode form attachment forward parameters")
    void shouldUrlEncodeFormAttachmentForwardParameters_whenCreatingTransportContainer() throws Exception {
        AtomicReference<String> forwardedPath = new AtomicReference<>();
        MockHttpServletRequest encodedRequest = requestRecordingForwardPath(forwardedPath);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        servletActionContextMock.when(ServletActionContext::getServletContext).thenReturn(new MockServletContext());
        action.request = encodedRequest;
        action.response = response;
        EctFormData.PatientForm formItem = new EctFormData.PatientForm("form_table",
                "Annual Review & Care+", 123, 456);

        FormTransportContainer formTransportContainer = ReflectionTestUtils.invokeMethod(action,
                "createFormTransportContainer", loggedInInfo, formItem, "456");

        assertThat(forwardedPath).hasValue("/form/forwardshortcutname?method=fetch"
                + "&formname=Annual+Review+%26+Care%2B&demographic_no=456&formId=123");
        assertThat(formTransportContainer.getProviderNo()).isEqualTo("999998");
    }

    @Test
    @DisplayName("should preserve form attachment authorization failures")
    void shouldPreserveAuthorizationFailure_whenFormAttachmentRenderingDenied() {
        AtomicReference<String> forwardedPath = new AtomicReference<>();
        MockHttpServletRequest forwardingRequest = requestRecordingForwardPath(forwardedPath);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        servletActionContextMock.when(ServletActionContext::getServletContext).thenReturn(new MockServletContext());
        action.request = forwardingRequest;
        action.response = response;
        EctFormData.PatientForm formItem = new EctFormData.PatientForm("form_table",
                "Annual Review & Care+", 123, 456);
        ArrayList<Object> attachments = new ArrayList<>();
        ArrayList<InputStream> streams = new ArrayList<>();
        when(faxManager.renderFaxDocument(eq(loggedInInfo), eq(FaxManager.TransactionType.FORM), any(FormTransportContainer.class)))
                .thenThrow(new RuntimeException("missing required sec object (_form)"));

        assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(action, "appendFormAttachments",
                loggedInInfo, attachments, streams, List.of(formItem), "456"))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("missing required sec object (_form)");

        assertThat(attachments).isEmpty();
        assertThat(streams).isEmpty();
        assertThat(forwardedPath).hasValue("/form/forwardshortcutname?method=fetch"
                + "&formname=Annual+Review+%26+Care%2B&demographic_no=456&formId=123");
    }

    @Test
    @DisplayName("should render patient-independent eForms with the consultation demographic")
    void shouldUseConsultationDemographic_whenEFormHasNoDemographic() throws Exception {
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        Path eFormPath = Files.write(tempDir.resolve("patient-independent-eform.pdf"),
                "%PDF-1.4".getBytes(StandardCharsets.US_ASCII));
        EFormData eFormData = new EFormData();
        eFormData.setId(915);
        eFormData.setDemographicId(null);
        ArrayList<Object> attachments = new ArrayList<>();
        ArrayList<InputStream> streams = new ArrayList<>();
        when(faxManager.renderFaxDocument(loggedInInfo, FaxManager.TransactionType.EFORM, 915, 456))
                .thenReturn(eFormPath);

        try {
            ReflectionTestUtils.invokeMethod(action, "appendEFormAttachments",
                    loggedInInfo, attachments, streams, List.of(eFormData), "456");

            assertThat(attachments).hasSize(1);
            assertThat(streams).hasSize(1);
        } finally {
            for (InputStream stream : streams) {
                stream.close();
            }
        }
    }

    @Test
    @DisplayName("should render eForms with their owner demographic")
    void shouldUseEFormDemographic_whenEFormHasDemographic() throws Exception {
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        Path eFormPath = Files.write(tempDir.resolve("patient-owned-eform.pdf"),
                "%PDF-1.4".getBytes(StandardCharsets.US_ASCII));
        EFormData eFormData = new EFormData();
        eFormData.setId(915);
        eFormData.setDemographicId(789);
        ArrayList<Object> attachments = new ArrayList<>();
        ArrayList<InputStream> streams = new ArrayList<>();
        when(faxManager.renderFaxDocument(loggedInInfo, FaxManager.TransactionType.EFORM, 915, 789))
                .thenReturn(eFormPath);

        try {
            ReflectionTestUtils.invokeMethod(action, "appendEFormAttachments",
                    loggedInInfo, attachments, streams, List.of(eFormData), "456");

            assertThat(attachments).hasSize(1);
            assertThat(streams).hasSize(1);
            org.mockito.Mockito.verify(faxManager)
                    .renderFaxDocument(loggedInInfo, FaxManager.TransactionType.EFORM, 915, 789);
        } finally {
            for (InputStream stream : streams) {
                stream.close();
            }
        }
    }

    @Test
    @DisplayName("should skip eForms when the consultation demographic is invalid")
    void shouldSkipEForms_whenConsultationDemographicInvalid() {
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        EFormData eFormData = new EFormData();
        eFormData.setId(915);
        ArrayList<Object> attachments = new ArrayList<>();
        ArrayList<InputStream> streams = new ArrayList<>();

        ReflectionTestUtils.invokeMethod(action, "appendEFormAttachments",
                loggedInInfo, attachments, streams, List.of(eFormData), "bad-demo");

        assertThat(attachments).isEmpty();
        assertThat(streams).isEmpty();
        verifyNoInteractions(faxManager);
    }

    @Test
    @DisplayName("should render HRM attachments when id metadata is numeric string")
    void shouldRenderHRMAttachment_whenIdMetadataIsNumericString() throws Exception {
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        HashMap<String, Object> hrm = new HashMap<>();
        hrm.put("id", "43");
        ArrayList<Object> attachments = new ArrayList<>();
        ArrayList<InputStream> streams = new ArrayList<>();

        try (MockedConstruction<HRMPDFCreator> hrmConstruction = mockConstruction(HRMPDFCreator.class)) {
            ReflectionTestUtils.invokeMethod(action, "appendHRMAttachments",
                    loggedInInfo, attachments, streams, List.of(hrm));

            assertThat(attachments).hasSize(1);
            assertThat(streams).hasSize(1);
            assertThat(hrmConstruction.constructed()).hasSize(1);
            org.mockito.Mockito.verify(hrmConstruction.constructed().get(0)).printPdf();
        } finally {
            for (InputStream stream : streams) {
                stream.close();
            }
        }
    }

    @Test
    @DisplayName("should skip stale form attachments with missing form id")
    void shouldSkipStaleFormAttachment_whenFormIdMissing() {
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        EctFormData.PatientForm form = new EctFormData.PatientForm("form_table", "Annual Review & Care+", null, 456);
        ArrayList<Object> attachments = new ArrayList<>();
        ArrayList<InputStream> streams = new ArrayList<>();

        ReflectionTestUtils.invokeMethod(action, "appendFormAttachments",
                loggedInInfo, attachments, streams, List.of(form), "456");

        assertThat(attachments).isEmpty();
        assertThat(streams).isEmpty();
        verifyNoInteractions(faxManager);
    }

    @Test
    @DisplayName("should return print error when resolved demographic is unauthorized")
    void shouldReturnPrintError_whenResolvedDemographicUnauthorized() {
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        request.addParameter("reqId", "9");
        request.addParameter("demographicNo", "456");
        ConsultationRequest consultationRequest = new ConsultationRequest();
        consultationRequest.setDemographicId(456);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_con", "r", null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_con", "r", "456")).thenReturn(false);
        when(consultationRequestDao.find(9)).thenReturn(consultationRequest);

        String result = action.execute();

        assertThat(result).isEqualTo("error");
        assertThat(request.getAttribute("printError")).isEqualTo(Boolean.TRUE);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    @DisplayName("should stream direct print PDF when attachments are complete")
    void shouldStreamDirectPrintPdf_whenAttachmentsComplete() throws Exception {
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        request.addParameter("reqId", "9");
        request.addParameter("demographicNo", "456");
        ConsultationRequest consultationRequest = new ConsultationRequest();
        consultationRequest.setDemographicId(456);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_con", "r", null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_con", "r", "456")).thenReturn(true);
        when(consultationRequestDao.find(9)).thenReturn(consultationRequest);
        when(consultationManager.getAttachedEForms("9")).thenReturn(List.of());
        when(consultationManager.getAttachedHRMDocuments(loggedInInfo, "456", "9"))
                .thenReturn(new ArrayList<>());
        when(consultationManager.getAttachedForms(loggedInInfo, 9, 456)).thenReturn(List.of());

        try (MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class);
                MockedConstruction<CommonLabResultData> ignoredLabs = mockConstruction(CommonLabResultData.class,
                        (mock, context) -> when(mock.populateLabResultsData(loggedInInfo, "456", "9", CommonLabResultData.ATTACHED))
                                .thenReturn(new ArrayList<>()));
                MockedConstruction<ConsultationPDFCreator> ignoredPdf = mockConstruction(ConsultationPDFCreator.class);
                MockedStatic<ConcatPDF> concatPdfMock = mockStatic(ConcatPDF.class)) {
            eDocUtilMock.when(() -> EDocUtil.listDocs(loggedInInfo, "456", "9", EDocUtil.ATTACHED))
                    .thenReturn(new ArrayList<>());
            concatPdfMock.when(() -> ConcatPDF.concat(any(List.class), any(OutputStream.class)))
                    .thenAnswer(invocation -> {
                        ((OutputStream) invocation.getArgument(1)).write(PDF_BYTES);
                        return 0;
                    });

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(response.getContentType()).isEqualTo("application/pdf");
            assertThat(response.getHeader("Content-Disposition"))
                    .startsWith("inline; filename=\"combinedPDF-");
            assertThat(response.getContentAsByteArray()).startsWith(PDF_BYTES);
        }
    }

    @Test
    @DisplayName("should fail direct print when any attachment is skipped")
    void shouldFailDirectPrint_whenAttachmentSkipped() throws Exception {
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        request.addParameter("reqId", "9");
        request.addParameter("demographicNo", "456");
        ConsultationRequest consultationRequest = new ConsultationRequest();
        consultationRequest.setDemographicId(456);
        EFormData eFormData = new EFormData();
        eFormData.setId(915);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_con", "r", null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_con", "r", "456")).thenReturn(true);
        when(consultationRequestDao.find(9)).thenReturn(consultationRequest);
        when(consultationManager.getAttachedEForms("9")).thenReturn(List.of(eFormData));
        when(faxManager.renderFaxDocument(loggedInInfo, FaxManager.TransactionType.EFORM, 915, 456))
                .thenReturn(null);
        when(consultationManager.getAttachedHRMDocuments(loggedInInfo, "456", "9"))
                .thenReturn(new ArrayList<>());
        when(consultationManager.getAttachedForms(loggedInInfo, 9, 456)).thenReturn(List.of());

        try (MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class);
                MockedConstruction<CommonLabResultData> ignoredLabs = mockConstruction(CommonLabResultData.class,
                        (mock, context) -> when(mock.populateLabResultsData(loggedInInfo, "456", "9", CommonLabResultData.ATTACHED))
                                .thenReturn(new ArrayList<>()));
                MockedConstruction<ConsultationPDFCreator> ignoredPdf = mockConstruction(ConsultationPDFCreator.class)) {
            eDocUtilMock.when(() -> EDocUtil.listDocs(loggedInInfo, "456", "9", EDocUtil.ATTACHED))
                    .thenReturn(new ArrayList<>());

            String result = action.execute();

            assertThat(result).isEqualTo("error");
            assertThat(request.getAttribute("printError")).isEqualTo(Boolean.TRUE);
            assertThat(response.getContentAsByteArray()).isEmpty();
        }
    }

    private void appendDocumentAttachments(ArrayList<Object> attachments, ArrayList<InputStream> streams, List<EDoc> docs) {
        ReflectionTestUtils.invokeMethod(action, "appendDocumentAttachments", attachments, streams, docs, tempDir.toString() + File.separator);
    }

    private void addRenderedFaxAttachment(ArrayList<Object> attachments, ArrayList<InputStream> streams, Path attachmentPath) {
        ReflectionTestUtils.invokeMethod(action, "addRenderedFaxAttachment", attachments, streams, attachmentPath, "EFORM", 45);
    }

    private EDoc printableDocument(String docId, String fileName, String contentType) {
        EDoc doc = new EDoc();
        doc.setDocId(docId);
        doc.setFileName(fileName);
        doc.setContentType(contentType);
        doc.setDescription("Consult attachment " + docId);
        return doc;
    }

    private EncounterForm encounterForm(String formName) {
        EncounterForm encounterForm = new EncounterForm();
        encounterForm.setFormName(formName);
        encounterForm.setFormValue("../form/forwardshortcutname.jsp?method=fetch&formname=Annual+Review+%26+Care%2B");
        encounterForm.setFormTable("");
        return encounterForm;
    }

    private MockHttpServletRequest requestRecordingForwardPath(AtomicReference<String> forwardedPath) {
        MockHttpServletRequest forwardingRequest = new MockHttpServletRequest() {
            @Override
            public RequestDispatcher getRequestDispatcher(String path) {
                forwardedPath.set(path);
                return new RequestDispatcher() {
                    @Override
                    public void forward(ServletRequest servletRequest, ServletResponse servletResponse) {
                        // No rendered body is required; this test only asserts the internal forward URL.
                    }

                    @Override
                    public void include(ServletRequest servletRequest, ServletResponse servletResponse) {
                        throw new UnsupportedOperationException("include is not used by this test");
                    }
                };
            }
        };
        forwardingRequest.setContextPath("/carlos");
        return forwardingRequest;
    }
}
