package com.neobank.identityservice.service;

import com.neobank.identityservice.exception.InvalidKycTransitionException;
import com.neobank.identityservice.exception.ResourceNotFoundException;
import tools.jackson.databind.ObjectMapper;
import com.neobank.identityservice.model.DocumentType;
import com.neobank.identityservice.model.KycRecord;
import com.neobank.identityservice.model.KycStatus;
import com.neobank.identityservice.model.User;
import com.neobank.identityservice.model.UserStatus;
import com.neobank.identityservice.repository.KycRecordRepository;
import org.springframework.mock.web.MockMultipartFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import com.neobank.identityservice.kyc.KycCrypto;
import com.neobank.identityservice.kyc.KycEncryptionProperties;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;

@ExtendWith(MockitoExtension.class)
class KycServiceTest {

    @Mock
    private KycRecordRepository kycRecordRepository;

    @Mock
    private DocumentStorage documentStorage;

    @Mock
    private DocumentStorageProperties storageProperties;

    @Spy
    private KycCrypto crypto = new KycCrypto(ephemeralKeys());

    @InjectMocks
    private KycService kycService;

    private static KycEncryptionProperties ephemeralKeys() {
        KycEncryptionProperties properties = new KycEncryptionProperties();
        properties.setAllowEphemeralKeys(true);
        return properties;
    }

    @Test
    void verificationOfPendingDocumentActivatesPendingUser() {
        User user = userWithStatus(UserStatus.PENDING_KYC);
        KycRecord record = record(user, KycStatus.PENDING);
        when(kycRecordRepository.findById(record.getId())).thenReturn(Optional.of(record));
        when(kycRecordRepository.save(record)).thenReturn(record);

        kycService.verifyDocument(record.getId());

        assertEquals(KycStatus.VERIFIED, record.getVerificationStatus());
        assertEquals(UserStatus.ACTIVE, user.getStatus());
        verify(kycRecordRepository).save(record);
    }

    @Test
    void rejectionKeepsUserInPendingKyc() {
        User user = userWithStatus(UserStatus.PENDING_KYC);
        KycRecord record = record(user, KycStatus.PENDING);
        when(kycRecordRepository.findById(record.getId())).thenReturn(Optional.of(record));
        when(kycRecordRepository.save(record)).thenReturn(record);

        kycService.rejectDocument(record.getId(), "Document illisible");

        assertEquals(KycStatus.REJECTED, record.getVerificationStatus());
        assertEquals(UserStatus.PENDING_KYC, user.getStatus());
    }

    @Test
    void alreadyDecidedDocumentCannotBeDecidedAgain() {
        KycRecord record = record(userWithStatus(UserStatus.PENDING_KYC), KycStatus.REJECTED);
        when(kycRecordRepository.findById(record.getId())).thenReturn(Optional.of(record));

        assertThrows(InvalidKycTransitionException.class,
                () -> kycService.verifyDocument(record.getId()));
    }

    @Test
    void missingDocumentReturnsNotFound() {
        UUID id = UUID.randomUUID();
        when(kycRecordRepository.findById(id)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> kycService.verifyDocument(id));
    }

    @Test
    void userDocumentResponseMasksNumberAndDoesNotExposeStoragePath() throws Exception {
        User user = userWithStatus(UserStatus.PENDING_KYC);
        KycRecord record = record(user, KycStatus.PENDING);
        record.setDocumentType(DocumentType.PASSPORT);
        record.setDocumentNumber("123456789");
        record.setStorageKey("private-storage-key");
        when(kycRecordRepository.findByUserId(user.getId())).thenReturn(java.util.List.of(record));

        var response = kycService.getUserDocuments(user).get(0);
        String responseJson = new ObjectMapper().writeValueAsString(response);

        assertEquals("*****6789", response.getDocumentNumberMasked());
        assertFalse(responseJson.contains("123456789"));
        assertFalse(responseJson.contains("private-storage-key"));
    }

    @Test
    void uploadRejectsFileWhoseContentDoesNotMatchItsExtension() {
        when(storageProperties.getMaxFileBytes()).thenReturn(10_000L);
        MockMultipartFile file = new MockMultipartFile(
                "file", "identity.pdf", "application/pdf", "not a pdf".getBytes()
        );

        assertThrows(com.neobank.identityservice.exception.InvalidRequestException.class,
                () -> kycService.submitDocument(
                        userWithStatus(UserStatus.PENDING_KYC), DocumentType.PASSPORT, "123456", file));
        verifyNoInteractions(documentStorage);
    }

    @Test
    void uploadStoresOnlyOpaqueKeyAndValidatedContentType() throws Exception {
        when(storageProperties.getMaxFileBytes()).thenReturn(10_000L);
        MockMultipartFile file = new MockMultipartFile(
                "file", "..\\identity.pdf", "application/pdf", "%PDF-1.7 sample".getBytes()
        );
        when(documentStorage.store(org.mockito.ArgumentMatchers.any(byte[].class))).thenReturn("4e20d468-b215-4fb1-b877-c035f43a84d2");
        when(kycRecordRepository.saveAndFlush(org.mockito.ArgumentMatchers.any(KycRecord.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        User user = userWithStatus(UserStatus.PENDING_KYC);

        var response = kycService.submitDocument(user, DocumentType.PASSPORT, "123456", file);

        var recordCaptor = org.mockito.ArgumentCaptor.forClass(KycRecord.class);
        verify(kycRecordRepository).saveAndFlush(recordCaptor.capture());
        assertEquals("4e20d468-b215-4fb1-b877-c035f43a84d2", recordCaptor.getValue().getStorageKey());
        assertEquals("application/pdf", recordCaptor.getValue().getContentType());
        assertEquals("**3456", response.getDocumentNumberMasked());

        // la pièce est chiffrée avant d'arriver sur le disque, et se déchiffre à l'identique
        var storedCaptor = org.mockito.ArgumentCaptor.forClass(byte[].class);
        verify(documentStorage).store(storedCaptor.capture());
        byte[] stored = storedCaptor.getValue();
        assertFalse(new String(stored, java.nio.charset.StandardCharsets.ISO_8859_1).contains("%PDF"));
        org.junit.jupiter.api.Assertions.assertArrayEquals(file.getBytes(), crypto.decryptFile(stored));
        // le numéro est chiffré en base, avec son empreinte
        String storedNumber = recordCaptor.getValue().getDocumentNumber();
        org.junit.jupiter.api.Assertions.assertTrue(storedNumber.startsWith("v1:"));
        assertFalse(storedNumber.contains("123456"));
        assertEquals("123456", crypto.decryptField(storedNumber));
        assertEquals(crypto.documentFingerprint("PASSPORT", "123456"), recordCaptor.getValue().getDocumentNumberHash());
    }

    @Test
    void uploadRefusesADocumentAlreadyVerifiedForAnotherCustomer() {
        when(storageProperties.getMaxFileBytes()).thenReturn(10_000L);
        MockMultipartFile file = new MockMultipartFile(
                "file", "identity.pdf", "application/pdf", "%PDF-1.7 sample".getBytes()
        );
        User user = userWithStatus(UserStatus.PENDING_KYC);
        String fingerprint = crypto.documentFingerprint("PASSPORT", "AB 12-34");
        when(kycRecordRepository.existsByDocumentNumberHashAndVerificationStatusAndUserIdNot(
                fingerprint, KycStatus.VERIFIED, user.getId())).thenReturn(true);

        assertThrows(com.neobank.identityservice.exception.InvalidRequestException.class,
                () -> kycService.submitDocument(user, DocumentType.PASSPORT, "ab1234", file));
        verifyNoInteractions(documentStorage);
    }

    @Test
    void adminDownloadReturnsTheDecryptedDocument() throws Exception {
        KycRecord record = record(userWithStatus(UserStatus.PENDING_KYC), KycStatus.PENDING);
        record.setStorageKey("4e20d468-b215-4fb1-b877-c035f43a84d2");
        record.setContentType("application/pdf");
        byte[] original = "%PDF-1.7 sample".getBytes();
        when(kycRecordRepository.findById(record.getId())).thenReturn(Optional.of(record));
        byte[] sealed = crypto.encryptFile(original);   // calculé avant le stub (crypto est un spy)
        when(documentStorage.load(record.getStorageKey()))
                .thenReturn(new org.springframework.core.io.ByteArrayResource(sealed));

        var file = kycService.getDocumentFile(record.getId());

        org.junit.jupiter.api.Assertions.assertArrayEquals(original, file.resource().getContentAsByteArray());
        assertEquals("application/pdf", file.contentType());
    }

    @Test
    void encryptedDocumentNumberIsMaskedAfterDecryption() {
        User user = userWithStatus(UserStatus.PENDING_KYC);
        KycRecord record = record(user, KycStatus.PENDING);
        record.setDocumentType(DocumentType.NATIONAL_ID);
        record.setDocumentNumber(crypto.encryptField("AB987654"));
        when(kycRecordRepository.findByUserId(user.getId())).thenReturn(java.util.List.of(record));

        assertEquals("****7654", kycService.getUserDocuments(user).get(0).getDocumentNumberMasked());
    }

    @Test
    void uploadRejectsFileLargerThanConfiguredLimitBeforeReadingIt() {
        when(storageProperties.getMaxFileBytes()).thenReturn(5L);
        MockMultipartFile file = new MockMultipartFile(
                "file", "identity.pdf", "application/pdf", "%PDF-1.7".getBytes()
        );

        assertThrows(com.neobank.identityservice.exception.InvalidRequestException.class,
                () -> kycService.submitDocument(
                        userWithStatus(UserStatus.PENDING_KYC), DocumentType.PASSPORT, "123456", file));
        verifyNoInteractions(documentStorage);
    }

    @Test
    void uploadRejectsEmptyFileAndUnsupportedExtensionBeforeStorage() {
        when(storageProperties.getMaxFileBytes()).thenReturn(10_000L);
        MockMultipartFile emptyFile = new MockMultipartFile(
                "file", "identity.pdf", "application/pdf", new byte[0]
        );
        MockMultipartFile unsupportedFile = new MockMultipartFile(
                "file", "identity.svg", "image/svg+xml", "<svg/>".getBytes()
        );

        assertThrows(com.neobank.identityservice.exception.InvalidRequestException.class,
                () -> kycService.submitDocument(
                        userWithStatus(UserStatus.PENDING_KYC), DocumentType.PASSPORT, "123456", emptyFile));
        assertThrows(com.neobank.identityservice.exception.InvalidRequestException.class,
                () -> kycService.submitDocument(
                        userWithStatus(UserStatus.PENDING_KYC), DocumentType.PASSPORT, "123456", unsupportedFile));

        verifyNoInteractions(documentStorage);
        verify(kycRecordRepository, never()).saveAndFlush(org.mockito.ArgumentMatchers.any(KycRecord.class));
    }

    @Test
    void uploadReportsStorageFailureAndDoesNotPersistMetadata() throws Exception {
        when(storageProperties.getMaxFileBytes()).thenReturn(10_000L);
        MockMultipartFile file = new MockMultipartFile(
                "file", "identity.pdf", "application/pdf", "%PDF-1.7 sample".getBytes()
        );
        when(documentStorage.store(org.mockito.ArgumentMatchers.any(byte[].class))).thenThrow(new java.io.IOException("storage unavailable"));

        assertThrows(IllegalStateException.class,
                () -> kycService.submitDocument(
                        userWithStatus(UserStatus.PENDING_KYC), DocumentType.PASSPORT, "123456", file));

        verify(kycRecordRepository, never()).saveAndFlush(org.mockito.ArgumentMatchers.any(KycRecord.class));
    }

    @Test
    void uploadRemovesStoredObjectWhenDatabaseWriteFails() throws Exception {
        when(storageProperties.getMaxFileBytes()).thenReturn(10_000L);
        MockMultipartFile file = new MockMultipartFile(
                "file", "identity.pdf", "application/pdf", "%PDF-1.7 sample".getBytes()
        );
        String storageKey = "4e20d468-b215-4fb1-b877-c035f43a84d2";
        when(documentStorage.store(org.mockito.ArgumentMatchers.any(byte[].class))).thenReturn(storageKey);
        doThrow(new IllegalStateException("database failure"))
                .when(kycRecordRepository).saveAndFlush(org.mockito.ArgumentMatchers.any(KycRecord.class));

        assertThrows(IllegalStateException.class,
                () -> kycService.submitDocument(
                        userWithStatus(UserStatus.PENDING_KYC), DocumentType.PASSPORT, "123456", file));

        verify(documentStorage).delete(storageKey);
    }

    private static User userWithStatus(UserStatus status) {
        return User.builder()
                .id(UUID.randomUUID())
                .email("person@example.com")
                .status(status)
                .build();
    }

    private static KycRecord record(User user, KycStatus status) {
        return KycRecord.builder()
                .id(UUID.randomUUID())
                .user(user)
                .verificationStatus(status)
                .build();
    }
}
