package com.nevis.search.rest

import com.nevis.search.model.ClientRecord
import com.nevis.search.service.ClientService
import com.nevis.search.model.CreateClientCommand
import com.nevis.search.generated.model.Client
import com.nevis.search.generated.model.CreateClientRequest
import jakarta.validation.Valid
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController
import java.net.URI

@RestController
class ClientController(
    private val clientService: ClientService
) {

    @PostMapping("/clients", produces = ["application/json"], consumes = ["application/json"])
    fun createClient(@Valid @RequestBody createClientRequest: CreateClientRequest): ResponseEntity<Client> {
        val created = clientService.create(
            CreateClientCommand(
                firstName = createClientRequest.firstName,
                lastName = createClientRequest.lastName,
                email = createClientRequest.email,
                description = createClientRequest.description,
                socialLinks = createClientRequest.socialLinks.orEmpty(),
            ),
        )
        return ResponseEntity
            .created(URI.create("/clients/${created.id}"))
            .body(created.toResponse())
    }
}

fun ClientRecord.toResponse(): Client = Client(
    id = id,
    firstName = firstName,
    lastName = lastName,
    email = email,
    socialLinks = socialLinks,
    createdAt = createdAt,
    description = description,
)
