package dev.kuml.core.ocl

import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlCollaboration
import dev.kuml.uml.UmlCollaborationUse
import dev.kuml.uml.UmlRoleBinding
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** UML-0045: `collaborationUse`, `representation`, and the use's `name`, `type`, `roleBinding` in OCL. */
class OclCollaborationUseNavigationTest :
    FunSpec({
        fun eval(
            self: Any,
            expr: String,
            model: List<Any>,
        ): Any? = OclEvaluator(self = self, model = model).eval(expr = OclParser(tokens = OclLexer.tokenize(expr)).parse())

        val auth = UmlCollaboration(id = "Auth", name = "Authentication")
        val use =
            UmlCollaborationUse(
                id = "S::login",
                name = "login",
                typeId = "Auth",
                roleBindings = listOf(UmlRoleBinding(roleId = "r", targetId = "t")),
            )
        val owner = UmlClass(id = "S", name = "S", collaborationUses = listOf(use), representationId = "S::login")
        val model = listOf(auth, owner)

        test("the uses, the representation and its type navigate") {
            eval(owner, "self.collaborationUse", model) shouldBe listOf(use)
            eval(owner, "self.collaborationUse->size()", model) shouldBe 1
            (eval(owner, "self.representation", model) as UmlCollaborationUse).name shouldBe "login"
            eval(owner, "self.representation.name", model) shouldBe "login"
            (eval(owner, "self.representation.type", model) as UmlCollaboration).name shouldBe "Authentication"
            eval(use, "self.roleBinding->size()", model) shouldBe 1
        }

        test("no representation is null, an unknown type is null") {
            val plain = owner.copy(representationId = null)
            eval(plain, "self.representation", listOf(plain)) shouldBe null
            eval(use, "self.type", listOf(owner)) shouldBe null
        }
    })
