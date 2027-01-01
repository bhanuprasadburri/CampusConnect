package com.campusconnect.service;

import com.campusconnect.model.*;
import com.campusconnect.exception.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import java.security.*;
import javax.crypto.*;
import javax.crypto.spec.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;

@Service
public class MfaService {
    private static final String ALPHABET="ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private final SecureRandom random=new SecureRandom();
    private final byte[] devKey=new byte[32];
    @Value("${app.auth.require-mfa:false}") private boolean mandatory;
    @Value("${app.auth.mfa-encryption-key:}") private String configuredKey;
    public MfaService(){random.nextBytes(devKey);}
    public boolean required(Role role){return mandatory&&Set.of(Role.ROLE_ADMIN,Role.ROLE_SYSTEM_ADMIN,Role.ROLE_PRINCIPAL,Role.ROLE_EXAMINATION,Role.ROLE_FACULTY,Role.ROLE_INSTRUCTOR,Role.ROLE_HOD,Role.ROLE_ADMISSIONS,Role.ROLE_LIBRARIAN,Role.ROLE_WARDEN,Role.ROLE_TRANSPORT,Role.ROLE_PLACEMENT,Role.ROLE_MANAGEMENT,Role.ROLE_COORDINATOR).contains(role);}
    public String newSecret(){byte[] b=new byte[20];random.nextBytes(b);return encode(b);}
    private byte[] key(){if(configuredKey.isBlank()){if(mandatory)throw new IllegalStateException("MFA encryption key not configured");return devKey;}byte[] k=Base64.getDecoder().decode(configuredKey);if(k.length!=32)throw new IllegalStateException("MFA encryption key must be 32 bytes");return k;}
    public String encrypt(String value){try{byte[] iv=new byte[12];random.nextBytes(iv);Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(key(),"AES"),new GCMParameterSpec(128,iv));byte[] encrypted=c.doFinal(value.getBytes(StandardCharsets.UTF_8));return Base64.getEncoder().encodeToString(ByteBuffer.allocate(iv.length+encrypted.length).put(iv).put(encrypted).array());}catch(GeneralSecurityException e){throw new IllegalStateException("Cannot protect MFA secret",e);}}
    private String decrypt(String value){try{byte[] raw=Base64.getDecoder().decode(value),iv=Arrays.copyOfRange(raw,0,12);Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,new SecretKeySpec(key(),"AES"),new GCMParameterSpec(128,iv));return new String(c.doFinal(raw,12,raw.length-12),StandardCharsets.UTF_8);}catch(GeneralSecurityException|IllegalArgumentException e){throw new IllegalStateException("Cannot read MFA secret",e);}}
    public long verify(String encrypted,String otp,Long last){
        if(otp==null||!otp.matches("[0-9]{6}"))return -1;
        long current=Instant.now().getEpochSecond()/30;byte[] secret=decode(decrypt(encrypted));
        for(long step=current-1;step<=current+1;step++)if((last==null||step>last)&&MessageDigest.isEqual(code(secret,step).getBytes(StandardCharsets.US_ASCII),otp.getBytes(StandardCharsets.US_ASCII)))return step;
        return -1;
    }
    private String code(byte[] secret,long step){try{Mac m=Mac.getInstance("HmacSHA1");m.init(new SecretKeySpec(secret,"HmacSHA1"));byte[] digest=m.doFinal(ByteBuffer.allocate(8).putLong(step).array());int off=digest[digest.length-1]&15,n=((digest[off]&127)<<24)|((digest[off+1]&255)<<16)|((digest[off+2]&255)<<8)|(digest[off+3]&255);return String.format(Locale.ROOT,"%06d",n%1000000);}catch(GeneralSecurityException e){throw new IllegalStateException(e);}}
    private static String encode(byte[] data){StringBuilder result=new StringBuilder();int buffer=0,bits=0;for(byte b:data){buffer=(buffer<<8)|(b&255);bits+=8;while(bits>=5){bits-=5;result.append(ALPHABET.charAt((buffer>>bits)&31));}}if(bits>0)result.append(ALPHABET.charAt((buffer<<(5-bits))&31));return result.toString();}
    private static byte[] decode(String s){java.io.ByteArrayOutputStream bytes=new java.io.ByteArrayOutputStream();int bits=0,buffer=0;for(char c:s.toCharArray()){int n=ALPHABET.indexOf(c);if(n<0)throw new IllegalArgumentException("Invalid Base32");buffer=(buffer<<5)|n;bits+=5;if(bits>=8){bits-=8;bytes.write((buffer>>bits)&255);}}return bytes.toByteArray();}
}
