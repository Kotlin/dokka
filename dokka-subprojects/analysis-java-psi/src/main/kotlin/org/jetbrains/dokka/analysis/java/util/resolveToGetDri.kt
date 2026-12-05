/*
 * Copyright 2014-2024 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.dokka.analysis.java.util

import com.intellij.psi.CommonClassNames
import com.intellij.psi.JavaPsiFacade
import com.intellij.psi.PsiClass
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiJavaCodeReferenceElement
import com.intellij.psi.PsiMethod
import com.intellij.psi.PsiModifier
import com.intellij.psi.PsiPolyVariantReference
import com.intellij.psi.PsiReference
import com.intellij.psi.impl.source.javadoc.PsiDocMethodOrFieldRef
import com.intellij.psi.util.PsiTreeUtil

// TODO [beresnev] get rid of
internal fun PsiElement.resolveToGetDri(): PsiElement? =
    reference?.resolveToDocumentedElement()

/**
 * Resolves a JavaDoc reference (used for `{@link}`, `{@linkplain}` and `@see` tags).
 *
*/
internal fun PsiReference.resolveToDocumentedElement(): PsiElement? {
    /**
    * [PsiReference.resolve] returns `null` for an ambiguous reference. This happens, in particular,
    * when a method overrides a method from the classpath that is also declared in several inherited
    * interfaces: e.g. `LinkedList#getFirst` is also declared in `Deque` and `SequencedCollection`, so a
    * `{@link #getFirst()}` inside a `LinkedList` subclass resolves to more than one candidate.
    *
    * Dokka links always point to a single declaration, so in that case we just take the first candidate.
    * It is the declaration from the nearest scope (PSI lists a class's own declarations before inherited
    * ones), so for an override of a classpath method it is the override itself — the natural default, since
    * the parent can always be linked explicitly via its class name.
    *
    * See https://github.com/Kotlin/dokka/issues/4543
    */
    resolve()?.let { return it }
    if (this is PsiPolyVariantReference) {
        multiResolve(false).firstOrNull()?.element?.let { return it }
    }
    return resolveInterfaceObjectMethod()
}

/**
 * Interfaces do not extend `java.lang.Object` in PSI, so Javadoc links like
 * `{@link SomeInterface#equals(Object)}` fail to resolve when the interface does not
 * explicitly redeclare the method. Per JLS 9.2, interfaces implicitly inherit public
 * methods of `java.lang.Object`, so fall back to resolving against `Object` when the
 * target class is an interface.
 */
private fun PsiReference.resolveInterfaceObjectMethod(): PsiMethod? {
    val memberRef = element as? PsiDocMethodOrFieldRef ?: return null
    val targetClass = resolveTargetClass(memberRef) ?: return null
    if (!targetClass.isInterface) return null

    val hashIndex = memberRef.text.indexOf('#')
    if (hashIndex < 0) return null
    val memberSignature = memberRef.text.substring(hashIndex + 1)

    val syntheticComment = JavaPsiFacade.getElementFactory(memberRef.project)
        .createDocCommentFromText("/** @see ${CommonClassNames.JAVA_LANG_OBJECT}#$memberSignature */", memberRef)
    val syntheticRef = PsiTreeUtil.findChildOfType(syntheticComment, PsiDocMethodOrFieldRef::class.java)?.reference
        ?: return null

    val resolved = syntheticRef.resolve()
        ?: (syntheticRef as? PsiPolyVariantReference)?.multiResolve(false)?.firstOrNull()?.element
    return (resolved as? PsiMethod)?.takeIf {
        !it.isConstructor && it.hasModifierProperty(PsiModifier.PUBLIC)
    }
}

private fun resolveTargetClass(memberRef: PsiDocMethodOrFieldRef): PsiClass? {
    val firstChild = memberRef.firstChild
    return if (firstChild != null && firstChild.text != "#") {
        val classRef = firstChild as? PsiJavaCodeReferenceElement
            ?: PsiTreeUtil.findChildOfType(firstChild, PsiJavaCodeReferenceElement::class.java)
        classRef?.resolve() as? PsiClass
    } else {
        PsiTreeUtil.getParentOfType(memberRef, PsiClass::class.java)
    }
}
