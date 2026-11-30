package com.restApi.bankApp.banking;

import com.fasterxml.jackson.databind.*;
import com.restApi.bankApp.banking.BankModels.*;
import jakarta.persistence.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Clock;
import java.util.List;
import java.util.function.Supplier;

@Service
public class Mutations {
    @PersistenceContext private EntityManager em;
    private final ObjectMapper json;
    private final Clock clock;
    public Mutations(ObjectMapper json, Clock clock) { this.json=json; this.clock=clock; }

    @Transactional
    public JsonNode execute(BankPrincipal user,String key,String operation,Object input,Supplier<?> action) {
        if(key==null || !key.matches("[A-Za-z0-9_-]{16,80}"))
            throw new ApiFailure(400,"An Idempotency-Key of 16–80 letters, digits, hyphens or underscores is required.");
        // Serialize writes for each actor across replicas. Transfer account locks are always acquired in ID order.
        // A locked entity fetch could also lock its eagerly joined account. Lock only the
        // identity row here, so opposite transfers still acquire ALL account locks in ID order.
        if(em.createNativeQuery("select id from auth where id=:id for update").setParameter("id",user.userId()).getResultList().isEmpty())
            throw new ApiFailure(401,"Sign in again.");
        String fingerprint;
        try { fingerprint=SessionService.hash(operation+"\n"+json.writeValueAsString(input)); }
        catch(Exception e) { throw new IllegalArgumentException("Invalid request."); }
        List<Receipt> prior=em.createQuery("select r from BankReceipt r where r.userId=:id and r.requestKey=:key",Receipt.class)
            .setParameter("id",user.userId()).setParameter("key",key).getResultList();
        if(!prior.isEmpty()) {
            Receipt receipt=prior.get(0);
            if(!receipt.getFingerprint().equals(fingerprint)) throw new ApiFailure(409,"This request key was already used for a different action.");
            try { return json.readTree(receipt.getResponse()); } catch(Exception e) { throw new IllegalStateException(e); }
        }
        JsonNode result=json.valueToTree(action.get()); em.flush();
        Receipt receipt=new Receipt(); receipt.setUserId(user.userId()); receipt.setRequestKey(key);
        receipt.setFingerprint(fingerprint); receipt.setResponse(result.toString()); receipt.setCreatedAt(clock.instant()); em.persist(receipt);
        return result;
    }
}
