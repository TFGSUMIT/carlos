package io.github.carlos_emr.carlos.managers;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.documentManager.ConvertToEdoc;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMUtil;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("EformDataManagerImpl PDF generation and lookup")
@Tag("unit")
@Tag("fast")
class EformDataManagerImplCreatePdfUnitTest extends CarlosUnitTestBase {

    @Mock private SecurityInfoManager securityInfoManager;
    @Mock private EFormDataDao eFormDataDao;
    @Mock private DocumentManager documentManager;
    @Mock private DocumentAttachmentManager documentAttachmentManager;
    @Mock private FormsManager formsManager;
    @Mock private LoggedInInfo loggedInInfo;

    private AutoCloseable mocks;
    private MockedStatic<ConvertToEdoc> convertToEdocMock;
    private EformDataManagerImpl manager;

    @BeforeEach
    void setUp() {
        mocks = MockitoAnnotations.openMocks(this);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(NioFileManager.class, org.mockito.Mockito.mock(NioFileManager.class));
        registerMock(DocumentAttachmentManager.class, documentAttachmentManager);
        registerMock(FormsManager.class, formsManager);

        manager = new EformDataManagerImpl();
        injectDependency(manager, "securityInfoManager", securityInfoManager);
        injectDependency(manager, "eFormDataDao", eFormDataDao);
        injectDependency(manager, "documentManager", documentManager);
        injectDependency(manager, "documentAttachmentManager", documentAttachmentManager);
        injectDependency(manager, "formsManager", formsManager);

        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_eform"), eq(SecurityInfoManager.READ), eq("123"))).thenReturn(true);

        EFormData eformData = new EFormData();
        eformData.setId(77);
        eformData.setDemographicId(123);
        eformData.setFormName("Consult Form");
        eformData.setFormData("<html></html>");
        when(eFormDataDao.find(77)).thenReturn(eformData);

        convertToEdocMock = mockStatic(ConvertToEdoc.class);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (convertToEdocMock != null) convertToEdocMock.close();
        if (mocks != null) mocks.close();
    }

    @Test
    @DisplayName("should throw PDFGenerationException when conversion returns null path")
    void shouldThrowPdfGenerationException_whenConversionReturnsNullPath() {
        convertToEdocMock.when(() -> ConvertToEdoc.saveAsTempPDF(any(EFormData.class))).thenReturn(null);

        assertThatThrownBy(() -> manager.createEformPDF(loggedInInfo, 77))
                .isInstanceOf(PDFGenerationException.class)
                .hasMessageContaining("HTML-to-PDF conversion");
    }

    @Test
    @DisplayName("should require demographic-scoped eForm read privilege for temporary PDF rendering")
    void shouldRequireDemographicScopedEformReadPrivilege_forTemporaryPdfRendering() {
        convertToEdocMock.when(() -> ConvertToEdoc.saveAsTempPDF(any(EFormData.class))).thenReturn(null);

        assertThatThrownBy(() -> manager.createEformPDF(loggedInInfo, 77))
                .isInstanceOf(PDFGenerationException.class);

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.READ, "123");
        verify(securityInfoManager, never()).hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.READ, null);
        verify(securityInfoManager, never()).hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.UPDATE, "123");
    }

    @Test
    @DisplayName("should throw SecurityException before rendering when demographic-scoped eForm read is denied")
    void shouldThrowSecurityException_whenDemographicScopedEformReadDenied() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.READ, "123")).thenReturn(false);

        assertThatThrownBy(() -> manager.createEformPDF(loggedInInfo, 77))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("missing required sec object (_eform)");

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.READ, "123");
        convertToEdocMock.verifyNoInteractions();
    }

    @Test
    @DisplayName("should throw SecurityException for missing eForm without broad read")
    void shouldThrowSecurityException_whenMissingEform() {
        assertThatThrownBy(() -> manager.createEformPDF(loggedInInfo, 404))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("missing required sec object (_eform)");

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.READ, null);
        convertToEdocMock.verifyNoInteractions();
    }

    @Test
    @DisplayName("should throw PDFGenerationException for missing eForm when broad read is allowed")
    void shouldThrowPdfGenerationException_whenMissingEformAndBroadReadAllowed() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.READ, null)).thenReturn(true);

        assertThatThrownBy(() -> manager.createEformPDF(loggedInInfo, 404))
                .isInstanceOf(PDFGenerationException.class)
                .hasMessageContaining("EForm could not be loaded for PDF generation");

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.READ, null);
        convertToEdocMock.verifyNoInteractions();
    }

    @Test
    @DisplayName("should throw SecurityException when broad eForm read is denied for lookup")
    void shouldThrowSecurityException_whenFindByFdidBroadReadDenied() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.READ, null)).thenReturn(false);

        assertThatThrownBy(() -> manager.findByFdid(loggedInInfo, 77))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("missing required sec object (_eform)");

        verify(eFormDataDao, never()).find(77);
    }

    @Test
    @DisplayName("should match attached eForm HRMs when id metadata is numeric string")
    void shouldMatchAttachedEFormHrmDocuments_whenIdMetadataIsNumericString() {
        HashMap<String, Object> hrmDocument = new HashMap<>();
        hrmDocument.put("id", "43");
        ArrayList<HashMap<String, ? extends Object>> allHrmDocuments = new ArrayList<>();
        allHrmDocuments.add(hrmDocument);
        when(documentAttachmentManager.getEFormAttachments(loggedInInfo, 77, DocumentType.HRM, 123))
                .thenReturn(List.of("43"));

        try (MockedStatic<HRMUtil> hrmUtilMock = mockStatic(HRMUtil.class)) {
            hrmUtilMock.when(() -> HRMUtil.listHRMDocuments(loggedInInfo, "report_date", false, "123", false))
                    .thenReturn(allHrmDocuments);

            ArrayList<HashMap<String, ? extends Object>> result =
                    manager.getHRMDocumentsAttachedToEForm(loggedInInfo, "77", "123");

            assertThat(result).containsExactly(hrmDocument);
        }
    }
}
